import React from 'react';
import type { Confidence, IdentifierType } from '../../types';

interface BadgeProps {
  children: React.ReactNode;
  variant?: 'default' | 'high' | 'medium' | 'low' | 'neutral' | 'outline' | 'info';
  size?: 'sm' | 'md';
  className?: string;
}

export const Badge: React.FC<BadgeProps> = ({
  children,
  variant = 'default',
  size = 'md',
  className = '',
}) => {
  const base = 'inline-flex items-center gap-1.5 font-medium rounded-full tracking-wide transition-colors';
  const sizeClasses = size === 'sm' ? 'px-2 py-0.5 text-xs' : 'px-2.5 py-1 text-xs';

  const variants = {
    default: 'bg-indigo-500/10 text-indigo-400 border border-indigo-500/20',
    high: 'bg-rose-500/10 text-rose-400 border border-rose-500/25',
    medium: 'bg-amber-500/10 text-amber-400 border border-amber-500/25',
    low: 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/25',
    neutral: 'bg-slate-800/60 text-slate-300 border border-slate-700/50',
    outline: 'bg-transparent text-slate-400 border border-slate-700/80',
    info: 'bg-cyan-500/10 text-cyan-400 border border-cyan-500/20',
  };

  return (
    <span className={`${base} ${sizeClasses} ${variants[variant]} ${className}`}>
      {children}
    </span>
  );
};

export const ConfidenceBadge: React.FC<{ confidence: Confidence; size?: 'sm' | 'md' }> = ({
  confidence,
  size = 'md',
}) => {
  if (confidence === 'HIGH') {
    return (
      <Badge variant="high" size={size}>
        <span className="w-1.5 h-1.5 rounded-full bg-rose-500 animate-pulse" />
        HIGH RISK
      </Badge>
    );
  }
  if (confidence === 'MEDIUM') {
    return (
      <Badge variant="medium" size={size}>
        <span className="w-1.5 h-1.5 rounded-full bg-amber-500" />
        MEDIUM RISK
      </Badge>
    );
  }
  return (
    <Badge variant="low" size={size}>
      <span className="w-1.5 h-1.5 rounded-full bg-emerald-500" />
      LOW RISK
    </Badge>
  );
};

export const IdentifierBadge: React.FC<{ type: IdentifierType }> = ({ type }) => {
  const meta: Record<IdentifierType, { label: string; bg: string; text: string; border: string }> = {
    AADHAAR: { label: 'Aadhaar (UIDAI)', bg: 'bg-purple-500/15', text: 'text-purple-300', border: 'border-purple-500/30' },
    PAN: { label: 'PAN Card', bg: 'bg-blue-500/15', text: 'text-blue-300', border: 'border-blue-500/30' },
    PHONE: { label: 'Indian Mobile', bg: 'bg-emerald-500/15', text: 'text-emerald-300', border: 'border-emerald-500/30' },
    EMAIL: { label: 'Email Address', bg: 'bg-amber-500/15', text: 'text-amber-300', border: 'border-amber-500/30' },
  };

  const item = meta[type] || { label: type, bg: 'bg-slate-800', text: 'text-slate-300', border: 'border-slate-700' };

  return (
    <span className={`inline-flex items-center px-2 py-0.5 rounded text-xs font-mono font-medium border ${item.bg} ${item.text} ${item.border}`}>
      {item.label}
    </span>
  );
};
