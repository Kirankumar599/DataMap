import { useState, useEffect, useCallback } from 'react';
import type { ActiveTab, HealthStatus, ScanHistoryItem } from './types';
import { checkBackendHealth, fetchScanHistory } from './services/api';
import { Sidebar } from './components/layout/Sidebar';
import { Header } from './components/layout/Header';
import { Dashboard } from './components/dashboard/Dashboard';
import { ScannerWorkflow } from './components/scanner/ScannerWorkflow';
import { ScanHistoryView } from './components/history/ScanHistoryView';
import { PrivacyView } from './components/privacy/PrivacyView';
import { ShieldCheck } from 'lucide-react';

export function App() {
  const [activeTab, setActiveTab] = useState<ActiveTab>('dashboard');
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const [history, setHistory] = useState<ScanHistoryItem[]>([]);
  const [isLoadingHistory, setIsLoadingHistory] = useState(false);

  const [backendHealth, setBackendHealth] = useState<HealthStatus | null>(null);
  const [checkingHealth, setCheckingHealth] = useState(false);

  // Health verification
  const verifyHealth = useCallback(async () => {
    setCheckingHealth(true);
    try {
      const res = await checkBackendHealth();
      setBackendHealth(res);
    } catch {
      setBackendHealth(null);
    } finally {
      setCheckingHealth(false);
    }
  }, []);

  // Fetch scan history
  const loadHistory = useCallback(async () => {
    setIsLoadingHistory(true);
    try {
      const items = await fetchScanHistory();
      setHistory(items);
    } catch {
      // Backend may be offline or starting up; keep existing list
    } finally {
      setIsLoadingHistory(false);
    }
  }, []);

  useEffect(() => {
    verifyHealth();
    loadHistory();

    // Periodic health poll every 30 seconds
    const interval = setInterval(verifyHealth, 30000);
    return () => clearInterval(interval);
  }, [verifyHealth, loadHistory]);

  return (
    <div className="min-h-screen bg-[#090a0f] text-slate-100 flex flex-col selection:bg-cyan-500/30 selection:text-cyan-200">
      {/* Sidebar Navigation */}
      <Sidebar
        activeTab={activeTab}
        setActiveTab={setActiveTab}
        isOpen={mobileMenuOpen}
        setIsOpen={setMobileMenuOpen}
        backendHealth={backendHealth}
        checkingHealth={checkingHealth}
        onRefreshHealth={verifyHealth}
      />

      {/* Main Content Area */}
      <div className="lg:pl-64 flex flex-col flex-1 min-h-screen">
        {/* Top Header */}
        <Header
          activeTab={activeTab}
          onOpenMobileMenu={() => setMobileMenuOpen(true)}
          onNewScanClick={() => setActiveTab('scan')}
        />

        {/* Dynamic Page Content */}
        <main className="flex-1 p-4 sm:p-6 lg:p-8 max-w-7xl mx-auto w-full">
          {activeTab === 'dashboard' && (
            <Dashboard
              history={history}
              isLoading={isLoadingHistory}
              onNewScan={() => setActiveTab('scan')}
              onViewHistory={() => setActiveTab('history')}
            />
          )}

          {activeTab === 'scan' && (
            <ScannerWorkflow onScanCompleted={loadHistory} />
          )}

          {activeTab === 'history' && (
            <ScanHistoryView
              history={history}
              isLoading={isLoadingHistory}
              onRefresh={loadHistory}
              onNewScan={() => setActiveTab('scan')}
            />
          )}

          {activeTab === 'privacy' && <PrivacyView />}
        </main>

        {/* Global Footer */}
        <footer className="border-t border-slate-800/80 bg-slate-950/40 py-6 px-4 lg:px-8 text-xs text-slate-500 mt-auto">
          <div className="max-w-7xl mx-auto flex flex-col sm:flex-row items-center justify-between gap-3 text-center sm:text-left">
            <div className="flex items-center gap-2">
              <ShieldCheck className="w-4 h-4 text-cyan-400" />
              <span>
                <strong className="text-slate-300">DataMap</strong> &bull; Indian Sensitive Data Detection & Masking Platform
              </span>
            </div>
            <div className="flex items-center gap-4 text-slate-400">
              <span className="font-mono">Spring Boot 4.1.3 + React</span>
              <span>&bull;</span>
              <span>PostgreSQL Metadata</span>
              <span>&bull;</span>
              <span>Verhoeff Checksum</span>
            </div>
          </div>
        </footer>
      </div>
    </div>
  );
}

export default App;
