import React from 'react';
import { Menu, Sparkles } from 'lucide-react';
import type { ActiveTab } from '../../types';

interface HeaderProps {
  activeTab: ActiveTab;
  onOpenMobileMenu: () => void;
  onNewScanClick: () => void;
}

export const Header: React.FC<HeaderProps> = ({
  activeTab,
  onOpenMobileMenu,
  onNewScanClick,
}) => {
  const titles: Record<ActiveTab, { title: string; subtitle: string }> = {
    dashboard: {
      title: 'Privacy Governance Dashboard',
      subtitle: 'Real-time overview of sensitive data detections and file masking metrics',
    },
    scan: {
      title: 'Scanner & Data Masker',
      subtitle: 'Upload CSV or XLSX datasets to detect and mask Indian identifiers',
    },
    history: {
      title: 'Scan Audit History',
      subtitle: 'Historical scan metadata and detected column statistics',
    },
    privacy: {
      title: 'Privacy Safeguards & Verhoeff Engine',
      subtitle: 'Architectural compliance and mathematical verification algorithms',
    },
  };

  const current = titles[activeTab] || titles.dashboard;

  return (
    <header className="h-16 border-b border-slate-800/80 bg-slate-950/70 backdrop-blur-xl px-4 lg:px-8 flex items-center justify-between sticky top-0 z-30">
      <div className="flex items-center gap-3">
        <button
          onClick={onOpenMobileMenu}
          className="lg:hidden p-2 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800"
          aria-label="Open navigation menu"
        >
          <Menu className="w-5 h-5" />
        </button>

        <div>
          <h1 className="text-base sm:text-lg font-semibold text-slate-100 flex items-center gap-2">
            {current.title}
          </h1>
          <p className="hidden md:block text-xs text-slate-400">{current.subtitle}</p>
        </div>
      </div>

      <div className="flex items-center gap-2.5">
        <button
          onClick={onNewScanClick}
          className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-cyan-500 hover:bg-cyan-400 text-slate-950 shadow-sm shadow-cyan-500/20 transition-all"
        >
          <Sparkles className="w-3.5 h-3.5" />
          <span>New Scan</span>
        </button>
      </div>
    </header>
  );
};
