import React, { useState } from 'react';
import {
  ShieldAlert,
  CheckCircle2,
  Download,
  Info,
  CheckSquare,
  Square,
  FileSpreadsheet,
  Lock,
  ArrowLeft,
} from 'lucide-react';
import type { ScanResponse, ColumnFinding } from '../../types';
import { Card } from '../common/Card';
import { Button } from '../common/Button';
import { ConfidenceBadge, IdentifierBadge } from '../common/Badge';

interface ScanResultsViewProps {
  scanResult: ScanResponse;
  originalFile: File;
  onMaskAndDownload: (selectedIndexes: number[]) => Promise<void>;
  isMasking: boolean;
  onReset: () => void;
  maskedFileDownloaded: boolean;
}

export const ScanResultsView: React.FC<ScanResultsViewProps> = ({
  scanResult,
  originalFile,
  onMaskAndDownload,
  isMasking,
  onReset,
  maskedFileDownloaded,
}) => {
  // Pre-select all detected columns by default
  const [selectedColumnIndexes, setSelectedColumnIndexes] = useState<number[]>(() =>
    scanResult.columns.map((c) => c.index)
  );

  const toggleColumn = (index: number) => {
    setSelectedColumnIndexes((prev) =>
      prev.includes(index) ? prev.filter((i) => i !== index) : [...prev, index]
    );
  };

  const selectAll = () => {
    setSelectedColumnIndexes(scanResult.columns.map((c) => c.index));
  };

  const deselectAll = () => {
    setSelectedColumnIndexes([]);
  };

  const handleMaskClick = async () => {
    if (selectedColumnIndexes.length === 0) return;
    await onMaskAndDownload(selectedColumnIndexes);
  };

  return (
    <div className="space-y-6">
      {/* Top Header Card */}
      <div className="p-6 rounded-2xl border border-slate-800 bg-slate-900/60 backdrop-blur-md flex flex-col md:flex-row items-start md:items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <div className="p-3 rounded-xl bg-cyan-500/10 border border-cyan-500/20 text-cyan-400">
            <FileSpreadsheet className="w-6 h-6" />
          </div>
          <div>
            <div className="flex items-center gap-2">
              <h2 className="text-lg font-bold text-slate-100 font-mono">{scanResult.fileName}</h2>
              <span className="px-2 py-0.5 rounded text-[11px] font-mono bg-slate-800 text-slate-300 border border-slate-700">
                {originalFile.name.endsWith('.xlsx') ? 'XLSX' : 'CSV'}
              </span>
            </div>
            <p className="text-xs text-slate-400 mt-0.5">
              Scan ID: <span className="font-mono text-slate-400">{scanResult.scanId}</span>
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2 self-stretch md:self-auto">
          <Button
            onClick={onReset}
            variant="secondary"
            size="sm"
            icon={<ArrowLeft className="w-4 h-4" />}
          >
            Scan Another File
          </Button>
        </div>
      </div>

      {/* Dataset Metrics Strip */}
      <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-3">
        <Card className="p-4 text-center">
          <span className="text-[11px] text-slate-400 font-medium uppercase tracking-wider">Total Rows</span>
          <div className="text-2xl font-bold font-mono text-slate-100 mt-1">
            {scanResult.rowCount.toLocaleString()}
          </div>
        </Card>

        <Card className="p-4 text-center">
          <span className="text-[11px] text-slate-400 font-medium uppercase tracking-wider">Total Columns</span>
          <div className="text-2xl font-bold font-mono text-slate-100 mt-1">
            {scanResult.columnCount}
          </div>
        </Card>

        <Card className="p-4 text-center">
          <span className="text-[11px] text-slate-400 font-medium uppercase tracking-wider">Flagged</span>
          <div className="text-2xl font-bold font-mono text-rose-400 mt-1">
            {scanResult.summary.flaggedColumns}
          </div>
        </Card>

        <Card className="p-4 text-center border-rose-500/20 bg-rose-500/5">
          <span className="text-[11px] text-rose-400 font-medium uppercase tracking-wider">High Risk</span>
          <div className="text-2xl font-bold font-mono text-rose-400 mt-1">
            {scanResult.summary.high}
          </div>
        </Card>

        <Card className="p-4 text-center border-amber-500/20 bg-amber-500/5">
          <span className="text-[11px] text-amber-400 font-medium uppercase tracking-wider">Medium Risk</span>
          <div className="text-2xl font-bold font-mono text-amber-400 mt-1">
            {scanResult.summary.medium}
          </div>
        </Card>

        <Card className="p-4 text-center border-emerald-500/20 bg-emerald-500/5">
          <span className="text-[11px] text-emerald-400 font-medium uppercase tracking-wider">Low Risk</span>
          <div className="text-2xl font-bold font-mono text-emerald-400 mt-1">
            {scanResult.summary.low}
          </div>
        </Card>
      </div>

      {/* Official Legal / Detection Disclaimer */}
      <div className="p-3.5 rounded-xl border border-slate-800 bg-slate-950/60 flex items-center gap-3 text-xs text-slate-400">
        <Info className="w-4 h-4 text-cyan-400 shrink-0" />
        <p>
          <strong className="text-slate-300">Privacy Notice:</strong> {scanResult.disclaimer} Original sensitive identifiers are never logged, stored in databases, or persisted on the server.
        </p>
      </div>

      {/* Flagged Columns & Masking Selection Box */}
      <Card>
        <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4 pb-4 border-b border-slate-800/80 mb-5">
          <div>
            <h3 className="text-base font-semibold text-slate-100 flex items-center gap-2">
              <ShieldAlert className="w-4 h-4 text-cyan-400" />
              Detected Sensitive Columns ({scanResult.columns.length})
            </h3>
            <p className="text-xs text-slate-400 mt-0.5">
              Select columns below to generate a sanitized, masked copy of your dataset.
            </p>
          </div>

          <div className="flex items-center gap-2">
            <button
              onClick={selectAll}
              className="px-2.5 py-1 rounded text-xs text-cyan-400 hover:text-cyan-300 hover:bg-slate-800 transition-colors font-medium"
            >
              Select All
            </button>
            <span className="text-slate-600">|</span>
            <button
              onClick={deselectAll}
              className="px-2.5 py-1 rounded text-xs text-slate-400 hover:text-slate-200 hover:bg-slate-800 transition-colors font-medium"
            >
              Deselect All
            </button>
          </div>
        </div>

        {/* Columns Grid / List */}
        {scanResult.columns.length > 0 ? (
          <div className="space-y-4">
            {scanResult.columns.map((col: ColumnFinding) => {
              const isSelected = selectedColumnIndexes.includes(col.index);

              return (
                <div
                  key={col.index}
                  onClick={() => toggleColumn(col.index)}
                  className={`p-4 rounded-xl border transition-all cursor-pointer ${
                    isSelected
                      ? 'border-cyan-500/40 bg-slate-900/90 shadow-md shadow-cyan-950/20'
                      : 'border-slate-800/80 bg-slate-950/40 hover:border-slate-700 opacity-75'
                  }`}
                >
                  <div className="flex flex-col md:flex-row items-start md:items-center justify-between gap-4">
                    {/* Checkbox and Column Meta */}
                    <div className="flex items-start gap-3">
                      <div className="mt-0.5 text-cyan-400">
                        {isSelected ? (
                          <CheckSquare className="w-5 h-5 text-cyan-400" />
                        ) : (
                          <Square className="w-5 h-5 text-slate-600" />
                        )}
                      </div>

                      <div>
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="text-sm font-bold text-slate-100 font-mono">
                            {col.name}
                          </span>
                          <span className="text-[11px] font-mono text-slate-400 px-1.5 py-0.5 rounded bg-slate-800">
                            Col #{col.index}
                          </span>
                          <IdentifierBadge type={col.type} />
                          <ConfidenceBadge confidence={col.confidence} size="sm" />
                        </div>

                        {/* Explainability Reasons */}
                        <div className="mt-2 space-y-1">
                          {col.reasons.map((reason, rIdx) => (
                            <div key={rIdx} className="text-xs text-slate-400 flex items-center gap-1.5">
                              <span className="w-1 h-1 rounded-full bg-cyan-400/80" />
                              <span>{reason}</span>
                            </div>
                          ))}
                        </div>
                      </div>
                    </div>

                    {/* Masked Preview Samples */}
                    <div className="w-full md:w-auto md:min-w-[240px] p-3 rounded-lg bg-slate-950/80 border border-slate-800/80 text-left">
                      <div className="text-[10px] uppercase tracking-wider text-slate-400 font-medium mb-1.5 flex items-center justify-between">
                        <span>Masked Samples</span>
                        <Lock className="w-3 h-3 text-cyan-400" />
                      </div>
                      <div className="space-y-1 font-mono text-xs">
                        {col.maskedSamples && col.maskedSamples.length > 0 ? (
                          col.maskedSamples.map((sample, sIdx) => (
                            <div key={sIdx} className="text-cyan-300/90 truncate">
                              {sample}
                            </div>
                          ))
                        ) : (
                          <div className="text-slate-400 italic">No samples captured</div>
                        )}
                      </div>
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        ) : (
          <div className="py-12 text-center text-slate-400 space-y-2">
            <CheckCircle2 className="w-10 h-10 text-emerald-400 mx-auto" />
            <h4 className="text-sm font-semibold text-slate-200">No Sensitive Identifiers Detected</h4>
            <p className="text-xs text-slate-400">
              None of the columns matched the criteria for Aadhaar, PAN, Indian Mobile, or Email identifiers.
            </p>
          </div>
        )}

        {/* Masking Submission Action Bar */}
        {scanResult.columns.length > 0 && (
          <div className="mt-6 pt-5 border-t border-slate-800 flex flex-col sm:flex-row items-center justify-between gap-4">
            <div className="text-xs text-slate-400">
              <span className="font-semibold text-slate-200">{selectedColumnIndexes.length}</span> of{' '}
              <span className="font-semibold text-slate-200">{scanResult.columns.length}</span> flagged columns selected
            </div>

            <Button
              onClick={handleMaskClick}
              disabled={selectedColumnIndexes.length === 0}
              isLoading={isMasking}
              size="lg"
              icon={<Download className="w-4 h-4" />}
            >
              Mask Selected Columns & Download ({selectedColumnIndexes.length})
            </Button>
          </div>
        )}

        {/* Download Success Notice */}
        {maskedFileDownloaded && (
          <div className="mt-4 p-4 rounded-xl border border-emerald-500/30 bg-emerald-500/10 text-emerald-300 text-xs flex items-center gap-3">
            <CheckCircle2 className="w-5 h-5 text-emerald-400 shrink-0" />
            <div>
              <p className="font-semibold">Masked file downloaded successfully!</p>
              <p className="text-emerald-400/80 mt-0.5">
                The sanitized file has been saved to your downloads folder with all selected columns masked.
              </p>
            </div>
          </div>
        )}
      </Card>
    </div>
  );
};
