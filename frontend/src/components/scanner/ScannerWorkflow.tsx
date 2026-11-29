import React, { useState } from 'react';
import { AlertCircle, RefreshCw, ShieldCheck } from 'lucide-react';
import type { ScanResponse } from '../../types';
import { uploadAndScanFile, maskAndDownloadFile, DataMapApiError } from '../../services/api';
import { FileUploader } from './FileUploader';
import { ScanResultsView } from './ScanResultsView';
import { Button } from '../common/Button';

interface ScannerWorkflowProps {
  onScanCompleted: () => void;
}

export const ScannerWorkflow: React.FC<ScannerWorkflowProps> = ({ onScanCompleted }) => {
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [isScanning, setIsScanning] = useState(false);
  const [uploadProgress, setUploadProgress] = useState(0);
  const [scanResult, setScanResult] = useState<ScanResponse | null>(null);
  const [scanError, setScanError] = useState<{ code: string; message: string } | null>(null);

  const [isMasking, setIsMasking] = useState(false);
  const [maskingError, setMaskingError] = useState<string | null>(null);
  const [maskedFileDownloaded, setMaskedFileDownloaded] = useState(false);

  const handleFileScan = async (file: File) => {
    setSelectedFile(file);
    setIsScanning(true);
    setUploadProgress(0);
    setScanError(null);
    setScanResult(null);
    setMaskedFileDownloaded(false);

    try {
      const result = await uploadAndScanFile(file, (progress) => {
        setUploadProgress(progress);
      });
      setScanResult(result);
      // Notify parent to refresh scan history
      onScanCompleted();
    } catch (err: any) {
      if (err instanceof DataMapApiError) {
        setScanError({ code: err.code, message: err.message });
      } else {
        setScanError({
          code: 'CONNECTION_FAILED',
          message: err.message || 'Failed to communicate with Spring Boot backend at http://localhost:8080.',
        });
      }
    } finally {
      setIsScanning(false);
    }
  };

  const handleMaskAndDownload = async (selectedIndexes: number[]) => {
    if (!selectedFile) return;

    setIsMasking(true);
    setMaskingError(null);
    setMaskedFileDownloaded(false);

    try {
      const { blob, filename } = await maskAndDownloadFile(selectedFile, selectedIndexes);

      // Trigger standard browser download
      const downloadUrl = window.URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = downloadUrl;
      link.download = filename;
      document.body.appendChild(link);
      link.click();
      window.URL.revokeObjectURL(downloadUrl);
      link.remove();

      setMaskedFileDownloaded(true);
    } catch (err: any) {
      if (err instanceof DataMapApiError) {
        setMaskingError(`${err.code}: ${err.message}`);
      } else {
        setMaskingError(err.message || 'Failed to generate and download masked file.');
      }
    } finally {
      setIsMasking(false);
    }
  };

  const handleReset = () => {
    setSelectedFile(null);
    setScanResult(null);
    setScanError(null);
    setMaskingError(null);
    setMaskedFileDownloaded(false);
  };

  return (
    <div className="space-y-6">
      {/* Top Banner Guide */}
      <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4 p-4 rounded-xl border border-slate-800 bg-slate-900/40">
        <div className="flex items-center gap-3">
          <div className="p-2 rounded-lg bg-cyan-500/10 text-cyan-400">
            <ShieldCheck className="w-5 h-5" />
          </div>
          <div>
            <h3 className="text-sm font-semibold text-slate-100">
              {scanResult ? 'Scan Results & Sanitization' : 'Upload & Sensitive Data Detection'}
            </h3>
            <p className="text-xs text-slate-400">
              {scanResult
                ? 'Review detected candidates, inspect reasons, and export a masked copy.'
                : 'Upload a CSV or XLSX file to evaluate columns for Aadhaar, PAN, Mobile, and Email.'}
            </p>
          </div>
        </div>

        {scanResult && (
          <Button onClick={handleReset} variant="secondary" size="sm" icon={<RefreshCw className="w-3.5 h-3.5" />}>
            New Upload
          </Button>
        )}
      </div>

      {/* Error Banner */}
      {scanError && (
        <div className="p-4 rounded-xl border border-rose-500/30 bg-rose-500/10 text-rose-300 text-xs flex items-start gap-3">
          <AlertCircle className="w-5 h-5 text-rose-400 shrink-0 mt-0.5" />
          <div className="space-y-1">
            <p className="font-semibold text-sm">Scan Failed ({scanError.code})</p>
            <p className="text-rose-300/90">{scanError.message}</p>
            <button
              onClick={handleReset}
              className="mt-2 text-rose-400 hover:text-rose-200 underline underline-offset-2 font-medium"
            >
              Try another file
            </button>
          </div>
        </div>
      )}

      {/* Masking Error Banner */}
      {maskingError && (
        <div className="p-4 rounded-xl border border-rose-500/30 bg-rose-500/10 text-rose-300 text-xs flex items-start gap-3">
          <AlertCircle className="w-5 h-5 text-rose-400 shrink-0 mt-0.5" />
          <div>
            <p className="font-semibold text-sm">Masking Failed</p>
            <p className="text-rose-300/90">{maskingError}</p>
          </div>
        </div>
      )}

      {/* State View: Uploader vs Results */}
      {!scanResult ? (
        <FileUploader
          onFileSelected={handleFileScan}
          isScanning={isScanning}
          uploadProgress={uploadProgress}
        />
      ) : (
        selectedFile && (
          <ScanResultsView
            scanResult={scanResult}
            originalFile={selectedFile}
            onMaskAndDownload={handleMaskAndDownload}
            isMasking={isMasking}
            onReset={handleReset}
            maskedFileDownloaded={maskedFileDownloaded}
          />
        )
      )}
    </div>
  );
};
