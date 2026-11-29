import React from 'react';

interface CardProps {
  children: React.ReactNode;
  className?: string;
  onClick?: () => void;
  hover?: boolean;
}

export const Card: React.FC<CardProps> = ({
  children,
  className = '',
  onClick,
  hover = false,
}) => {
  const hoverClass = hover
    ? 'hover:border-slate-700 hover:bg-slate-900/80 transition-all duration-200 cursor-pointer shadow-lg hover:shadow-cyan-950/20'
    : '';

  return (
    <div
      onClick={onClick}
      className={`rounded-xl border border-slate-800/90 bg-slate-900/60 p-5 backdrop-blur-md transition-all ${hoverClass} ${className}`}
    >
      {children}
    </div>
  );
};

export const CardHeader: React.FC<{
  title: string;
  subtitle?: string;
  action?: React.ReactNode;
  icon?: React.ReactNode;
}> = ({ title, subtitle, action, icon }) => (
  <div className="flex items-start justify-between gap-4 mb-4 pb-3 border-b border-slate-800/60">
    <div className="flex items-center gap-3">
      {icon && (
        <div className="p-2 rounded-lg bg-slate-800/80 border border-slate-700/60 text-cyan-400">
          {icon}
        </div>
      )}
      <div>
        <h3 className="text-base font-semibold text-slate-100">{title}</h3>
        {subtitle && <p className="text-xs text-slate-400 mt-0.5">{subtitle}</p>}
      </div>
    </div>
    {action && <div>{action}</div>}
  </div>
);
