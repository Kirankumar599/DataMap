import React, { useState } from 'react';
import {
  History,
  FileSpreadsheet,
  Search,
  RefreshCw,
  AlertTriangle,
  CheckCircle2,
} from 'lucide-react';
import type { ScanHistoryItem } from '../../types';
import { formatDate, formatDateTime } from '../../utils/dateUtils';
import { Card, CardHeader } from '../common/Card';
import { Button } from '../common/Button';

interface ScanHistoryViewProps {
  history: ScanHistoryItem[];
  isLoading: boolean;
  onRefresh: () => void;
  onNewScan: () => void;
}

export const ScanHistoryView: React.FC<ScanHistoryViewProps> = ({
  history,
  isLoading,
  onRefresh,
  onNewScan,
}) => {
  const [searchQuery, setSearchQuery] = useState('');
  const [filterType, setFilterType] = useState<'ALL' | 'CSV' | 'XLSX'>('ALL');

  // Filter items
  const filteredHistory = history.filter((item) => {
    const matchesSearch = item.fileName.toLowerCase().includes(searchQuery.toLowerCase());
    const matchesType =
      filterType === 'ALL' || item.fileType.toUpperCase() === filterType;
    return matchesSearch && matchesType;
  });

  return (
    <div className="space-y-6">
      {/* Top Filter Bar */}
      <div className="p-4 rounded-xl border border-slate-800 bg-slate-900/60 backdrop-blur-md flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3">
        <div className="relative flex-1 max-w-md">
          <Search className="w-4 h-4 text-slate-500 absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search by file name..."
            className="w-full pl-9 pr-4 py-2 bg-slate-950/80 border border-slate-800 rounded-lg text-xs text-slate-200 placeholder-slate-500 focus:outline-none focus:border-cyan-500 transition-colors"
          />
        </div>

        <div className="flex items-center gap-2">
          {/* File type filter buttons */}
          <div className="inline-flex rounded-lg p-1 bg-slate-950/80 border border-slate-800 text-xs">
            {(['ALL', 'CSV', 'XLSX'] as const).map((type) => (
              <button
                key={type}
                onClick={() => setFilterType(type)}
                className={`px-3 py-1 rounded-md font-medium transition-colors ${
                  filterType === type
                    ? 'bg-slate-800 text-cyan-400 font-semibold'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                {type}
              </button>
            ))}
          </div>

          <Button
            onClick={onRefresh}
            variant="secondary"
            size="sm"
            isLoading={isLoading}
            icon={<RefreshCw className="w-3.5 h-3.5" />}
          >
            Refresh
          </Button>
        </div>
      </div>

      {/* Main Table Card */}
      <Card>
        <CardHeader
          title="Scan Audit Log"
          subtitle={`Showing ${filteredHistory.length} of ${history.length} persisted records`}
          icon={<History className="w-4 h-4" />}
          action={
            <Button onClick={onNewScan} size="sm">
              New Scan
            </Button>
          }
        />

        {filteredHistory.length > 0 ? (
          <>
            {/* Desktop Table View */}
            <div className="hidden md:block overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead>
                  <tr className="border-b border-slate-800 text-slate-400 font-medium uppercase tracking-wider">
                    <th className="py-3 px-3">File Name</th>
                    <th className="py-3 px-3">Format</th>
                    <th className="py-3 px-3">Rows</th>
                    <th className="py-3 px-3">Columns</th>
                    <th className="py-3 px-3">Flagged Sensitive</th>
                    <th className="py-3 px-3">Scan Timestamp</th>
                    <th className="py-3 px-3 text-right">Duration</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/60">
                  {filteredHistory.map((scan) => (
                    <tr key={scan.id} className="hover:bg-slate-800/40 transition-colors">
                      <td className="py-3 px-3 font-mono font-medium text-slate-100 flex items-center gap-2">
                        <FileSpreadsheet className="w-4 h-4 text-cyan-400 shrink-0" />
                        <span className="truncate max-w-[220px]" title={scan.fileName}>
                          {scan.fileName}
                        </span>
                      </td>
                      <td className="py-3 px-3">
                        <span className="px-2 py-0.5 rounded text-[10px] font-mono bg-slate-800 text-slate-300 border border-slate-700">
                          {scan.fileType}
                        </span>
                      </td>
                      <td className="py-3 px-3 font-mono text-slate-300">
                        {scan.rowCount.toLocaleString()}
                      </td>
                      <td className="py-3 px-3 font-mono text-slate-300">
                        {scan.columnCount}
                      </td>
                      <td className="py-3 px-3">
                        {scan.flaggedColumns > 0 ? (
                          <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded text-xs font-mono font-medium bg-rose-500/10 text-rose-400 border border-rose-500/20">
                            <AlertTriangle className="w-3 h-3" />
                            {scan.flaggedColumns} flagged
                          </span>
                        ) : (
                          <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded text-xs font-mono font-medium bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
                            <CheckCircle2 className="w-3 h-3" />
                            Clean (0)
                          </span>
                        )}
                      </td>
                      <td className="py-3 px-3 text-slate-400">
                        {formatDateTime(scan.createdAt)}
                      </td>
                      <td className="py-3 px-3 text-right font-mono text-slate-300">
                        {scan.durationMs} ms
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            {/* Mobile Responsive Cards */}
            <div className="md:hidden space-y-3">
              {filteredHistory.map((scan) => (
                <div
                  key={scan.id}
                  className="p-3.5 rounded-xl border border-slate-800 bg-slate-950/60 space-y-2 text-xs"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-mono font-semibold text-slate-100 truncate">
                      {scan.fileName}
                    </span>
                    <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-slate-800 text-slate-300 border border-slate-700">
                      {scan.fileType}
                    </span>
                  </div>

                  <div className="grid grid-cols-2 gap-2 text-[11px] text-slate-400 pt-1">
                    <div>
                      <span>Rows:</span>{' '}
                      <strong className="text-slate-200 font-mono">{scan.rowCount}</strong>
                    </div>
                    <div>
                      <span>Columns:</span>{' '}
                      <strong className="text-slate-200 font-mono">{scan.columnCount}</strong>
                    </div>
                    <div>
                      <span>Duration:</span>{' '}
                      <strong className="text-cyan-400 font-mono">{scan.durationMs} ms</strong>
                    </div>
                    <div>
                      <span>Date:</span>{' '}
                      <span className="text-slate-300">{formatDate(scan.createdAt)}</span>
                    </div>
                  </div>

                  <div className="pt-2 border-t border-slate-800/80">
                    {scan.flaggedColumns > 0 ? (
                      <span className="text-rose-400 font-bold font-mono">
                        {scan.flaggedColumns} sensitive columns detected
                      </span>
                    ) : (
                      <span className="text-emerald-400 font-mono">No sensitive columns flagged</span>
                    )}
                  </div>
                </div>
              ))}
            </div>
          </>
        ) : (
          <div className="py-12 text-center text-slate-500 text-xs space-y-2">
            <History className="w-8 h-8 mx-auto text-slate-600" />
            <p>No matching scan records found.</p>
          </div>
        )}
      </Card>
    </div>
  );
};
