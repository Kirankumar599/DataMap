import React from 'react';
import {
  ShieldCheck,
  Database,
  Cpu,
  Search,
  FileSpreadsheet,
  CheckCircle2,
} from 'lucide-react';
import { Card, CardHeader } from '../common/Card';

export const PrivacyView: React.FC = () => {
  return (
    <div className="space-y-6">
      {/* Top Banner */}
      <div className="p-6 rounded-2xl border border-cyan-500/20 bg-gradient-to-r from-slate-900 via-slate-900 to-indigo-950/40">
        <div className="flex items-start gap-4">
          <div className="p-3 rounded-xl bg-cyan-500/10 border border-cyan-500/20 text-cyan-400">
            <ShieldCheck className="w-6 h-6" />
          </div>
          <div>
            <h2 className="text-xl font-bold text-slate-100">
              DataMap Privacy Architecture & Algorithmic Defense
            </h2>
            <p className="text-xs text-slate-300 mt-1 leading-relaxed max-w-3xl">
              DataMap is engineered from first principles with zero-retention privacy safeguards.
              Under no circumstances are raw customer PII values, original files, or unmasked records
              persisted into the database, written to temporary disks, or emitted to server logs.
            </p>
          </div>
        </div>
      </div>

      {/* 4 Pillars Grid */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        {/* Pillar 1 */}
        <Card>
          <CardHeader
            title="1. Zero Raw PII Storage Policy"
            subtitle="Metadata-only persistence in PostgreSQL"
            icon={<Database className="w-4 h-4 text-cyan-400" />}
          />
          <div className="space-y-2 text-xs text-slate-400 leading-relaxed">
            <p>
              The Spring Boot backend records only high-level audit metadata in the <code className="text-cyan-300 font-mono">scans</code> and <code className="text-cyan-300 font-mono">column_findings</code> database tables:
            </p>
            <ul className="space-y-1 list-disc list-inside text-slate-300 font-mono text-[11px]">
              <li>Scan UUID, filename, and file format (CSV/XLSX)</li>
              <li>Row count, column count, and flagged column count</li>
              <li>Column index, identifier type, and confidence score</li>
              <li>Scan duration in milliseconds and execution timestamp</li>
            </ul>
            <p className="text-rose-400 font-medium pt-1">
              &bull; Raw cell values, uploaded files, and parsed rows are NEVER persisted.
            </p>
          </div>
        </Card>

        {/* Pillar 2 */}
        <Card>
          <CardHeader
            title="2. Verhoeff Dihedral Group D5 Checksum"
            subtitle="Mathematical validation for Aadhaar numbers"
            icon={<Cpu className="w-4 h-4 text-purple-400" />}
          />
          <div className="space-y-2 text-xs text-slate-400 leading-relaxed">
            <p>
              Rather than assuming any 12-digit number is an Aadhaar identifier, DataMap validates candidates using the <strong className="text-slate-200">Verhoeff algorithm</strong> over dihedral group $D_5$.
            </p>
            <p>
              This algorithm detects 100% of single-digit transcription errors and 100% of adjacent transposition errors.
              If numbers match 12 digits but fail the Verhoeff checksum, DataMap scores this as a negative signal, avoiding false positives on account numbers or serial keys.
            </p>
          </div>
        </Card>

        {/* Pillar 3 */}
        <Card>
          <CardHeader
            title="3. Levenshtein Fuzzy Header Matching"
            subtitle="Handling typos, abbreviations, and spelling variations"
            icon={<Search className="w-4 h-4 text-emerald-400" />}
          />
          <div className="space-y-2 text-xs text-slate-400 leading-relaxed">
            <p>
              Headers are normalized by stripping punctuation, converting to lowercase, and collapsing multiple spaces.
              DataMap applies classical Levenshtein edit distance ($sim \approx 0.80$) across keyword dictionaries:
            </p>
            <div className="grid grid-cols-2 gap-2 text-[11px] font-mono text-slate-300 pt-1">
              <div className="p-2 rounded bg-slate-950 border border-slate-800">
                Aadhaar: <span className="text-cyan-400">aadhar, adhar, uid</span>
              </div>
              <div className="p-2 rounded bg-slate-950 border border-slate-800">
                PAN: <span className="text-cyan-400">pan, pancard, pan no</span>
              </div>
              <div className="p-2 rounded bg-slate-950 border border-slate-800">
                Mobile: <span className="text-cyan-400">phone, cell, contact</span>
              </div>
              <div className="p-2 rounded bg-slate-950 border border-slate-800">
                Email: <span className="text-cyan-400">e-mail, mail, user email</span>
              </div>
            </div>
          </div>
        </Card>

        {/* Pillar 4 */}
        <Card>
          <CardHeader
            title="4. Systematic Spread Sampling"
            subtitle="O(1) scalable sampling for datasets of any size"
            icon={<FileSpreadsheet className="w-4 h-4 text-amber-400" />}
          />
          <div className="space-y-2 text-xs text-slate-400 leading-relaxed">
            <p>
              To process files up to 10 MB with low latency, DataMap limits sample inspection to at most 200 non-empty values per column.
            </p>
            <p>
              Rather than naively sampling only the first 200 rows (which could be biased by sequential ordering or mock data), samples are evenly spaced across the entire file using systematic sampling:
            </p>
            <div className="p-2 rounded bg-slate-950 border border-slate-800 text-[11px] font-mono text-cyan-300">
              index = floor(i * totalNonEmpty / maxSampleSize)
            </div>
          </div>
        </Card>
      </div>

      {/* Verification Statement */}
      <Card className="border-cyan-500/30 bg-slate-950/70">
        <div className="flex items-center gap-3">
          <CheckCircle2 className="w-5 h-5 text-cyan-400 shrink-0" />
          <div className="text-xs text-slate-300">
            <strong className="text-slate-100">Candidate Match Disclaimer:</strong> Detections are candidate matches based on format rules, holder type logic, and mathematical checksums—not legal proof of identity.
          </div>
        </div>
      </Card>
    </div>
  );
};
