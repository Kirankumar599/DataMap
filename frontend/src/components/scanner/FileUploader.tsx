import React, { useState, useRef } from 'react';
import { Upload, FileSpreadsheet, AlertCircle, CheckCircle, X } from 'lucide-react';
import { Button } from '../common/Button';

interface FileUploaderProps {
  onFileSelected: (file: File) => void;
  isScanning: boolean;
  uploadProgress: number;
}

const MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024; // 10 MB

export const FileUploader: React.FC<FileUploaderProps> = ({
  onFileSelected,
  isScanning,
  uploadProgress,
}) => {
  const [dragActive, setDragActive] = useState(false);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [validationError, setValidationError] = useState<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);

  const validateAndSetFile = (file: File) => {
    setValidationError(null);

    // Validate size
    if (file.size > MAX_FILE_SIZE_BYTES) {
      setValidationError('File size exceeds the 10 MB limit.');
      setSelectedFile(null);
      return;
    }

    if (file.size === 0) {
      setValidationError('Selected file is empty.');
      setSelectedFile(null);
      return;
    }

    // Validate extension
    const name = file.name.toLowerCase();
    if (!name.endsWith('.csv') && !name.endsWith('.xlsx')) {
      if (name.endsWith('.xls')) {
        setValidationError('Legacy .xls format is not supported. Please upload a modern .xlsx or .csv file.');
      } else {
        setValidationError('Unsupported file format. Please upload a .csv or .xlsx file.');
      }
      setSelectedFile(null);
      return;
    }

    setSelectedFile(file);
  };

  const handleDrag = (e: React.DragEvent) => {
    e.preventDefault();
    e.stopPropagation();
    if (e.type === 'dragenter' || e.type === 'dragover') {
      setDragActive(true);
    } else if (e.type === 'dragleave') {
      setDragActive(false);
    }
  };

  const handleDrop = (e: React.DragEvent) => {
    e.preventDefault();
    e.stopPropagation();
    setDragActive(false);

    if (e.dataTransfer.files && e.dataTransfer.files[0]) {
      validateAndSetFile(e.dataTransfer.files[0]);
    }
  };

  const handleInputChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files[0]) {
      validateAndSetFile(e.target.files[0]);
    }
  };

  const formatFileSize = (bytes: number): string => {
    if (bytes < 1024) return bytes + ' B';
    if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB';
    return (bytes / (1024 * 1024)).toFixed(2) + ' MB';
  };

  const handleStartScan = () => {
    if (selectedFile) {
      onFileSelected(selectedFile);
    }
  };

  return (
    <div className="space-y-4">
      {/* Drag & Drop Box */}
      <div
        onDragEnter={handleDrag}
        onDragOver={handleDrag}
        onDragLeave={handleDrag}
        onDrop={handleDrop}
        onClick={() => !isScanning && fileInputRef.current?.click()}
        className={`relative border-2 border-dashed rounded-2xl p-8 md:p-12 text-center cursor-pointer transition-all duration-200 backdrop-blur-md ${
          dragActive
            ? 'border-cyan-400 bg-cyan-950/20 scale-[0.99]'
            : 'border-slate-800 hover:border-slate-700 bg-slate-900/40 hover:bg-slate-900/60'
        } ${isScanning ? 'pointer-events-none opacity-80' : ''}`}
      >
        <input
          ref={fileInputRef}
          type="file"
          accept=".csv,.xlsx"
          onChange={handleInputChange}
          className="hidden"
          disabled={isScanning}
        />

        <div className="flex flex-col items-center justify-center space-y-3">
          <div className="w-14 h-14 rounded-2xl bg-cyan-500/10 border border-cyan-500/20 flex items-center justify-center text-cyan-400 shadow-inner shadow-cyan-500/20">
            <Upload className="w-7 h-7" />
          </div>

          <div>
            <p className="text-base font-semibold text-slate-100">
              Drag & drop your dataset here, or <span className="text-cyan-400 underline underline-offset-4">browse</span>
            </p>
            <p className="text-xs text-slate-400 mt-1">
              Supports <span className="text-slate-300 font-mono">.CSV</span> and{' '}
              <span className="text-slate-300 font-mono">.XLSX</span> files up to 10 MB
            </p>
          </div>

          <div className="flex items-center gap-2 pt-2 text-[11px] text-slate-400">
            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-slate-800/80 border border-slate-700">
              Aadhaar numbers
            </span>
            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-slate-800/80 border border-slate-700">
              PAN numbers
            </span>
            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-slate-800/80 border border-slate-700">
              Indian Mobile
            </span>
            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-slate-800/80 border border-slate-700">
              Emails
            </span>
          </div>
        </div>
      </div>

      {/* Validation Error Message */}
      {validationError && (
        <div className="p-3.5 rounded-xl bg-rose-500/10 border border-rose-500/30 text-rose-400 text-xs flex items-center gap-2.5">
          <AlertCircle className="w-4 h-4 shrink-0" />
          <span>{validationError}</span>
        </div>
      )}

      {/* Selected File Card */}
      {selectedFile && !validationError && (
        <div className="p-4 rounded-xl border border-slate-800 bg-slate-900/80 backdrop-blur-sm flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4">
          <div className="flex items-center gap-3 min-w-0">
            <div className="p-2.5 rounded-lg bg-cyan-500/10 border border-cyan-500/20 text-cyan-400">
              <FileSpreadsheet className="w-5 h-5" />
            </div>
            <div className="min-w-0">
              <p className="text-sm font-semibold text-slate-100 font-mono truncate max-w-xs sm:max-w-md">
                {selectedFile.name}
              </p>
              <p className="text-xs text-slate-400 mt-0.5">
                {formatFileSize(selectedFile.size)} &bull; Ready for privacy inspection
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2 w-full sm:w-auto">
            {!isScanning && (
              <button
                onClick={() => setSelectedFile(null)}
                className="p-2 text-slate-400 hover:text-rose-400 rounded-lg hover:bg-slate-800 transition-colors"
                title="Remove file"
              >
                <X className="w-4 h-4" />
              </button>
            )}
            <Button
              onClick={handleStartScan}
              isLoading={isScanning}
              className="w-full sm:w-auto"
              icon={<CheckCircle className="w-4 h-4" />}
            >
              Analyze & Scan File
            </Button>
          </div>
        </div>
      )}

      {/* Progress Bar during active scan */}
      {isScanning && (
        <div className="p-4 rounded-xl border border-cyan-500/30 bg-slate-900/90 space-y-2">
          <div className="flex items-center justify-between text-xs">
            <span className="text-cyan-400 font-medium">Scanning file with Spring Boot Engine...</span>
            <span className="text-slate-400 font-mono">{uploadProgress}%</span>
          </div>
          <div className="w-full h-2 rounded-full bg-slate-800 overflow-hidden">
            <div
              className="h-full bg-gradient-to-r from-cyan-500 to-indigo-500 transition-all duration-300 rounded-full"
              style={{ width: `${Math.max(uploadProgress, 15)}%` }}
            />
          </div>
          <p className="text-[11px] text-slate-400">
            Applying Verhoeff checksum algorithm and regex pattern evaluation...
          </p>
        </div>
      )}
    </div>
  );
};
