import React from 'react';
import {
  ShieldAlert,
  LayoutDashboard,
  ScanEye,
  History,
  ShieldCheck,
  CheckCircle2,
  XCircle,
  RefreshCw,
  X,
} from 'lucide-react';
import type { ActiveTab, HealthStatus } from '../../types';

interface SidebarProps {
  activeTab: ActiveTab;
  setActiveTab: (tab: ActiveTab) => void;
  isOpen: boolean;
  setIsOpen: (open: boolean) => void;
  backendHealth: HealthStatus | null;
  checkingHealth: boolean;
  onRefreshHealth: () => void;
}

export const Sidebar: React.FC<SidebarProps> = ({
  activeTab,
  setActiveTab,
  isOpen,
  setIsOpen,
  backendHealth,
  checkingHealth,
  onRefreshHealth,
}) => {
  const navItems: { id: ActiveTab; label: string; icon: React.ReactNode; badge?: string }[] = [
    { id: 'dashboard', label: 'Dashboard', icon: <LayoutDashboard className="w-4 h-4" /> },
    { id: 'scan', label: 'Scanner & Masker', icon: <ScanEye className="w-4 h-4" />, badge: 'Core' },
    { id: 'history', label: 'Scan History', icon: <History className="w-4 h-4" /> },
    { id: 'privacy', label: 'Privacy Safeguards', icon: <ShieldCheck className="w-4 h-4" /> },
  ];

  const isOnline = backendHealth?.status === 'ok';

  return (
    <>
      {/* Mobile Backdrop */}
      {isOpen && (
        <div
          className="fixed inset-0 z-40 bg-black/70 backdrop-blur-sm lg:hidden transition-opacity"
          onClick={() => setIsOpen(false)}
        />
      )}

      {/* Sidebar Container */}
      <aside
        className={`fixed top-0 bottom-0 left-0 z-50 w-64 border-r border-slate-800/80 bg-slate-950/95 lg:bg-slate-950/70 backdrop-blur-xl flex flex-col justify-between transition-transform duration-300 ease-in-out ${
          isOpen ? 'translate-x-0' : '-translate-x-full lg:translate-x-0'
        }`}
      >
        {/* Top: Logo & Nav */}
        <div>
          {/* Brand Header */}
          <div className="h-16 flex items-center justify-between px-5 border-b border-slate-800/80">
            <div className="flex items-center gap-2.5">
              <div className="w-9 h-9 rounded-lg bg-gradient-to-tr from-cyan-600 to-indigo-500 p-0.5 shadow-md shadow-cyan-500/20">
                <div className="w-full h-full bg-slate-950 rounded-[7px] flex items-center justify-center">
                  <ShieldAlert className="w-5 h-5 text-cyan-400" />
                </div>
              </div>
              <div>
                <div className="flex items-center gap-1.5">
                  <span className="font-bold text-base text-slate-100 tracking-tight">DataMap</span>
                  <span className="px-1.5 py-0.2 rounded text-[10px] font-mono bg-cyan-500/10 text-cyan-400 border border-cyan-500/20">
                    v1.0
                  </span>
                </div>
                <p className="text-[11px] text-slate-400">Sensitive Data Masker</p>
              </div>
            </div>

            {/* Mobile close button */}
            <button
              onClick={() => setIsOpen(false)}
              className="lg:hidden p-1.5 rounded-md text-slate-400 hover:text-white hover:bg-slate-800"
            >
              <X className="w-5 h-5" />
            </button>
          </div>

          {/* Navigation Links */}
          <nav className="p-3 space-y-1">
            <div className="px-3 py-2 text-[11px] font-semibold tracking-wider uppercase text-slate-500">
              Navigation
            </div>
            {navItems.map((item) => {
              const active = activeTab === item.id;
              return (
                <button
                  key={item.id}
                  onClick={() => {
                    setActiveTab(item.id);
                    setIsOpen(false);
                  }}
                  className={`w-full flex items-center justify-between px-3 py-2.5 rounded-lg text-sm font-medium transition-all ${
                    active
                      ? 'bg-cyan-500/10 text-cyan-400 border border-cyan-500/25 shadow-sm shadow-cyan-950'
                      : 'text-slate-400 hover:text-slate-200 hover:bg-slate-900 border border-transparent'
                  }`}
                >
                  <div className="flex items-center gap-2.5">
                    <span className={active ? 'text-cyan-400' : 'text-slate-400'}>{item.icon}</span>
                    <span>{item.label}</span>
                  </div>
                  {item.badge && (
                    <span className="px-1.5 py-0.5 rounded text-[10px] font-mono bg-slate-800 text-slate-400 border border-slate-700/60">
                      {item.badge}
                    </span>
                  )}
                </button>
              );
            })}
          </nav>
        </div>

        {/* Bottom: Backend Status & Project Info */}
        <div className="p-4 border-t border-slate-800/80 space-y-3">
          {/* Backend Health Card */}
          <div className="p-3 rounded-lg bg-slate-900/80 border border-slate-800 text-xs">
            <div className="flex items-center justify-between mb-1.5">
              <span className="text-slate-400 font-medium">Spring Boot Engine</span>
              <button
                onClick={onRefreshHealth}
                disabled={checkingHealth}
                title="Re-check backend status"
                className="text-slate-500 hover:text-cyan-400 p-0.5 rounded transition-colors disabled:opacity-50"
              >
                <RefreshCw className={`w-3 h-3 ${checkingHealth ? 'animate-spin text-cyan-400' : ''}`} />
              </button>
            </div>
            <div className="flex items-center gap-2">
              {isOnline ? (
                <>
                  <CheckCircle2 className="w-3.5 h-3.5 text-emerald-400" />
                  <span className="text-emerald-400 font-mono font-medium">Online (Port 8080)</span>
                </>
              ) : (
                <>
                  <XCircle className="w-3.5 h-3.5 text-rose-400" />
                  <span className="text-rose-400 font-mono font-medium">Offline / Connecting...</span>
                </>
              )}
            </div>
          </div>

          {/* Privacy badge */}
          <div className="flex items-center gap-2 text-[11px] text-slate-400 px-1">
            <ShieldCheck className="w-3.5 h-3.5 text-cyan-400 shrink-0" />
            <span>Zero raw PII storage policy enforced</span>
          </div>
        </div>
      </aside>
    </>
  );
};
