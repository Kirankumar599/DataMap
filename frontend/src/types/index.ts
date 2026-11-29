/**
 * DataMap Core Type Definitions matching backend DTO contracts.
 */

export type IdentifierType = 'AADHAAR' | 'PAN' | 'PHONE' | 'EMAIL';

export type Confidence = 'HIGH' | 'MEDIUM' | 'LOW';

export interface ColumnFinding {
  index: number;
  name: string;
  type: IdentifierType;
  confidence: Confidence;
  reasons: string[];
  maskedSamples: string[];
}

export interface ScanSummary {
  flaggedColumns: number;
  high: number;
  medium: number;
  low: number;
}

export interface ScanResponse {
  scanId: string;
  fileName: string;
  rowCount: number;
  columnCount: number;
  summary: ScanSummary;
  columns: ColumnFinding[];
  disclaimer: string;
}

export interface ScanHistoryItem {
  id: string;
  fileName: string;
  fileType: 'CSV' | 'XLSX' | string;
  rowCount: number;
  columnCount: number;
  flaggedColumns: number;
  createdAt: string | number[];
  durationMs: number;
}

export interface ApiErrorResponse {
  error: string;
  message: string;
}

export interface HealthStatus {
  status: string;
}

export type ActiveTab = 'dashboard' | 'scan' | 'history' | 'privacy';
