import React from 'react';
import {
  FileSpreadsheet,
  ShieldAlert,
  Layers,
  ArrowRight,
  TrendingUp,
  History,
  CheckCircle2,
  FileCheck2,
  AlertTriangle,
} from 'lucide-react';
import type { ScanHistoryItem } from '../../types';
import { formatDate, formatDateTime } from '../../utils/dateUtils';
import { Card, CardHeader } from '../common/Card';
import { Button } from '../common/Button';

interface DashboardProps {
  history: ScanHistoryItem[];
  isLoading: boolean;
  onNewScan: () => void;
  onViewHistory: () => void;
}

export const Dashboard: React.FC<DashboardProps> = ({
  history,
  isLoading,
  onNewScan,
  onViewHistory,
}) => {
  // Compute authentic stats strictly from actual history
  const totalScans = history.length;
  const totalFlaggedColumns = history.reduce((acc, curr) => acc + (curr.flaggedColumns || 0), 0);
  const totalRowsScanned = history.reduce((acc, curr) => acc + (curr.rowCount || 0), 0);
  const totalColumnsScanned = history.reduce((acc, curr) => acc + (curr.columnCount || 0), 0);

  const csvCount = history.filter((h) => h.fileType?.toUpperCase() === 'CSV').length;
  const xlsxCount = history.filter((h) => h.fileType?.toUpperCase() === 'XLSX').length;

  const latestScan = history.length > 0 ? history[0] : null;

  return (
    <div className="space-y-6">
      {/* Hero Welcome Banner */}
      <div className="relative overflow-hidden rounded-2xl border border-cyan-500/20 bg-gradient-to-r from-cyan-950/40 via-slate-900 to-indigo-950/30 p-6 md:p-8 backdrop-blur-xl">
        <div className="relative z-10 max-w-2xl">
          <div className="inline-flex items-center gap-2 px-2.5 py-1 rounded-full text-xs font-medium bg-cyan-500/10 text-cyan-300 border border-cyan-500/20 mb-3">
            <span className="w-2 h-2 rounded-full bg-cyan-400 animate-pulse" />
            Privacy Protection & Identifier Detection
          </div>
          <h2 className="text-2xl md:text-3xl font-bold text-slate-50 tracking-tight">
            Indian Sensitive Data Detection & Masking Engine
          </h2>
          <p className="text-sm text-slate-300 mt-2 leading-relaxed">
            Scan your CSV and Excel datasets to uncover Aadhaar numbers (with Verhoeff checksum validation),
            PAN cards, Indian mobile numbers, and email addresses. Mask sensitive data with zero server-side PII retention.
          </p>

          <div className="flex flex-wrap items-center gap-3 mt-5">
            <Button onClick={onNewScan} size="md" icon={<ArrowRight className="w-4 h-4" />}>
              Scan New Dataset
            </Button>
            <Button onClick={onViewHistory} variant="secondary" size="md" icon={<History className="w-4 h-4" />}>
              Audit History ({totalScans})
            </Button>
          </div>
        </div>

        {/* Subtle decorative background gradient */}
        <div className="absolute -right-10 -bottom-10 w-72 h-72 rounded-full bg-cyan-500/10 blur-3xl pointer-events-none" />
      </div>

      {/* KPI Stats Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        {/* Total Scans */}
        <Card className="relative overflow-hidden">
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-slate-400 uppercase tracking-wider">Total Scans</span>
            <div className="p-2 rounded-lg bg-cyan-500/10 text-cyan-400 border border-cyan-500/20">
              <FileCheck2 className="w-4 h-4" />
            </div>
          </div>
          <div className="mt-3">
            <span className="text-3xl font-bold text-slate-100 font-mono tracking-tight">
              {isLoading ? '...' : totalScans}
            </span>
          </div>
          <p className="text-xs text-slate-400 mt-1 flex items-center gap-1">
            <span className="text-slate-300 font-medium">{csvCount}</span> CSVs &bull;{' '}
            <span className="text-slate-300 font-medium">{xlsxCount}</span> XLSX files
          </p>
        </Card>

        {/* Flagged Sensitive Columns */}
        <Card className="relative overflow-hidden">
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-slate-400 uppercase tracking-wider">Flagged Columns</span>
            <div className="p-2 rounded-lg bg-rose-500/10 text-rose-400 border border-rose-500/20">
              <AlertTriangle className="w-4 h-4" />
            </div>
          </div>
          <div className="mt-3">
            <span className="text-3xl font-bold text-rose-400 font-mono tracking-tight">
              {isLoading ? '...' : totalFlaggedColumns}
            </span>
          </div>
          <p className="text-xs text-slate-400 mt-1">
            Aadhaar, PAN, Phone & Email identifiers
          </p>
        </Card>

        {/* Rows Evaluated */}
        <Card className="relative overflow-hidden">
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-slate-400 uppercase tracking-wider">Rows Scanned</span>
            <div className="p-2 rounded-lg bg-indigo-500/10 text-indigo-400 border border-indigo-500/20">
              <Layers className="w-4 h-4" />
            </div>
          </div>
          <div className="mt-3">
            <span className="text-3xl font-bold text-slate-100 font-mono tracking-tight">
              {isLoading ? '...' : totalRowsScanned.toLocaleString()}
            </span>
          </div>
          <p className="text-xs text-slate-400 mt-1">
            Across {totalColumnsScanned} total columns
          </p>
        </Card>

        {/* System Architecture Status */}
        <Card className="relative overflow-hidden">
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-slate-400 uppercase tracking-wider">Privacy Model</span>
            <div className="p-2 rounded-lg bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
              <CheckCircle2 className="w-4 h-4" />
            </div>
          </div>
          <div className="mt-3">
            <span className="text-xl font-bold text-emerald-400 tracking-tight">
              Zero PII Retention
            </span>
          </div>
          <p className="text-xs text-slate-400 mt-1">
            Raw cell values never hit database or logs
          </p>
        </Card>
      </div>

      {/* Middle Section: Latest Scan & Recent History */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Latest Scan Overview */}
        <Card className="lg:col-span-1 flex flex-col justify-between">
          <div>
            <CardHeader
              title="Latest Scan Report"
              subtitle="Most recent dataset evaluated"
              icon={<TrendingUp className="w-4 h-4" />}
            />

            {latestScan ? (
              <div className="space-y-4">
                <div className="p-3.5 rounded-lg bg-slate-950/60 border border-slate-800">
                  <div className="text-xs text-slate-400 mb-1">File Name</div>
                  <div className="text-sm font-semibold text-slate-100 truncate font-mono">
                    {latestScan.fileName}
                  </div>
                  <div className="flex items-center gap-2 mt-2">
                    <span className="px-2 py-0.5 rounded text-[11px] font-mono bg-cyan-500/10 text-cyan-400 border border-cyan-500/20">
                      {latestScan.fileType}
                    </span>
                    <span className="text-xs text-slate-400">
                      {formatDateTime(latestScan.createdAt)}
                    </span>
                  </div>
                </div>

                <div className="grid grid-cols-2 gap-2 text-xs">
                  <div className="p-2.5 rounded-lg bg-slate-950/40 border border-slate-800/80">
                    <div className="text-slate-400">Rows</div>
                    <div className="text-base font-bold text-slate-100 font-mono mt-0.5">
                      {latestScan.rowCount}
                    </div>
                  </div>
                  <div className="p-2.5 rounded-lg bg-slate-950/40 border border-slate-800/80">
                    <div className="text-slate-400">Columns</div>
                    <div className="text-base font-bold text-slate-100 font-mono mt-0.5">
                      {latestScan.columnCount}
                    </div>
                  </div>
                  <div className="p-2.5 rounded-lg bg-slate-950/40 border border-slate-800/80">
                    <div className="text-slate-400">Flagged Columns</div>
                    <div className="text-base font-bold text-rose-400 font-mono mt-0.5">
                      {latestScan.flaggedColumns}
                    </div>
                  </div>
                  <div className="p-2.5 rounded-lg bg-slate-950/40 border border-slate-800/80">
                    <div className="text-slate-400">Scan Duration</div>
                    <div className="text-base font-bold text-cyan-400 font-mono mt-0.5">
                      {latestScan.durationMs} ms
                    </div>
                  </div>
                </div>
              </div>
            ) : (
              <div className="py-8 text-center text-slate-500 text-xs">
                No scans executed yet. Run your first file scan to see metrics here.
              </div>
            )}
          </div>

          <div className="mt-4 pt-3 border-t border-slate-800/60">
            <Button
              onClick={onNewScan}
              variant="secondary"
              size="sm"
              className="w-full justify-center"
              icon={<ArrowRight className="w-3.5 h-3.5" />}
            >
              Analyze Another Dataset
            </Button>
          </div>
        </Card>

        {/* Recent Scan History Table */}
        <Card className="lg:col-span-2">
          <CardHeader
            title="Recent Scan Audit Log"
            subtitle="Metadata persisted in PostgreSQL database"
            icon={<History className="w-4 h-4" />}
            action={
              <button
                onClick={onViewHistory}
                className="text-xs text-cyan-400 hover:text-cyan-300 font-medium inline-flex items-center gap-1"
              >
                View all ({history.length}) &rarr;
              </button>
            }
          />

          {history.length > 0 ? (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead>
                  <tr className="border-b border-slate-800 text-slate-400 font-medium uppercase tracking-wider">
                    <th className="py-2.5 px-3">File</th>
                    <th className="py-2.5 px-3">Type</th>
                    <th className="py-2.5 px-3">Rows</th>
                    <th className="py-2.5 px-3">Flagged</th>
                    <th className="py-2.5 px-3">Scan Date</th>
                    <th className="py-2.5 px-3 text-right">Duration</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/60">
                  {history.slice(0, 5).map((scan) => (
                    <tr key={scan.id} className="hover:bg-slate-800/30 transition-colors">
                      <td className="py-2.5 px-3 font-mono font-medium text-slate-200 truncate max-w-[180px]">
                        {scan.fileName}
                      </td>
                      <td className="py-2.5 px-3">
                        <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-slate-800 text-slate-300 border border-slate-700">
                          {scan.fileType}
                        </span>
                      </td>
                      <td className="py-2.5 px-3 font-mono text-slate-300">{scan.rowCount}</td>
                      <td className="py-2.5 px-3 font-mono">
                        {scan.flaggedColumns > 0 ? (
                          <span className="text-rose-400 font-bold">{scan.flaggedColumns} sensitive</span>
                        ) : (
                          <span className="text-emerald-400">Clean (0)</span>
                        )}
                      </td>
                      <td className="py-2.5 px-3 text-slate-400">
                        {formatDate(scan.createdAt)}
                      </td>
                      <td className="py-2.5 px-3 text-right font-mono text-slate-400">
                        {scan.durationMs} ms
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : (
            <div className="py-12 text-center space-y-3">
              <FileSpreadsheet className="w-10 h-10 text-slate-600 mx-auto" />
              <p className="text-sm text-slate-400">No scan records available in database</p>
              <Button onClick={onNewScan} size="sm">
                Upload & Scan File Now
              </Button>
            </div>
          )}
        </Card>
      </div>

      {/* Indian Identifier Coverage Grid */}
      <Card>
        <CardHeader
          title="Supported Indian Sensitive Identifiers"
          subtitle="Rule-based matching, pattern validation, and mathematical checksum engine"
          icon={<ShieldAlert className="w-4 h-4" />}
        />
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4 mt-2">
          <div className="p-4 rounded-xl bg-slate-950/50 border border-slate-800/80">
            <div className="flex items-center justify-between mb-2">
              <span className="font-semibold text-slate-200 text-sm">Aadhaar (UIDAI)</span>
              <span className="px-2 py-0.5 rounded text-[10px] font-mono bg-purple-500/10 text-purple-300 border border-purple-500/25">
                D5 Checksum
              </span>
            </div>
            <p className="text-xs text-slate-400 leading-relaxed">
              12 digits with initial digit 2–9. Validates using the <strong>Verhoeff algorithm</strong> over dihedral group $D_5$ to reject arbitrary numeric sequences.
            </p>
            <div className="mt-3 text-[11px] font-mono text-slate-400 bg-slate-900 px-2 py-1 rounded border border-slate-800">
              Mask: <span className="text-cyan-400">XXXX-XXXX-0124</span>
            </div>
          </div>

          <div className="p-4 rounded-xl bg-slate-950/50 border border-slate-800/80">
            <div className="flex items-center justify-between mb-2">
              <span className="font-semibold text-slate-200 text-sm">PAN Card</span>
              <span className="px-2 py-0.5 rounded text-[10px] font-mono bg-blue-500/10 text-blue-300 border border-blue-500/25">
                Income Tax
              </span>
            </div>
            <p className="text-xs text-slate-400 leading-relaxed">
              10 characters format <code className="text-blue-300">[A-Z]&#123;5&#125;[0-9]&#123;4&#125;[A-Z]</code>. Verifies 4th character against valid holder categories (P, C, H, F, A, T, B, L, J, G).
            </p>
            <div className="mt-3 text-[11px] font-mono text-slate-400 bg-slate-900 px-2 py-1 rounded border border-slate-800">
              Mask: <span className="text-cyan-400">XXXXXX234F</span>
            </div>
          </div>

          <div className="p-4 rounded-xl bg-slate-950/50 border border-slate-800/80">
            <div className="flex items-center justify-between mb-2">
              <span className="font-semibold text-slate-200 text-sm">Indian Mobile</span>
              <span className="px-2 py-0.5 rounded text-[10px] font-mono bg-emerald-500/10 text-emerald-300 border border-emerald-500/25">
                Telecom
              </span>
            </div>
            <p className="text-xs text-slate-400 leading-relaxed">
              10 digits starting with 6, 7, 8, or 9. Normalizes prefixes <code className="text-emerald-300">+91</code>, <code className="text-emerald-300">91</code>, and <code className="text-emerald-300">0</code> with hyphens and spaces.
            </p>
            <div className="mt-3 text-[11px] font-mono text-slate-400 bg-slate-900 px-2 py-1 rounded border border-slate-800">
              Mask: <span className="text-cyan-400">XXXXXX3210</span>
            </div>
          </div>

          <div className="p-4 rounded-xl bg-slate-950/50 border border-slate-800/80">
            <div className="flex items-center justify-between mb-2">
              <span className="font-semibold text-slate-200 text-sm">Email Address</span>
              <span className="px-2 py-0.5 rounded text-[10px] font-mono bg-amber-500/10 text-amber-300 border border-amber-500/25">
                RFC Practical
              </span>
            </div>
            <p className="text-xs text-slate-400 leading-relaxed">
              Practical regex with local and domain validity checks. Rejects consecutive dots and invalid boundaries.
            </p>
            <div className="mt-3 text-[11px] font-mono text-slate-400 bg-slate-900 px-2 py-1 rounded border border-slate-800">
              Mask: <span className="text-cyan-400">r***@gmail.com</span>
            </div>
          </div>
        </div>
      </Card>
    </div>
  );
};
