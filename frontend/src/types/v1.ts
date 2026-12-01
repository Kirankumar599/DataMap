/**
 * Frozen v1 API Contract Types for DataMap: Privacy Release Gate.
 * Shared contract between React Frontend and Spring Boot Backend (/api/v1/*).
 */

export type FileRole = 'REFERENCE_POPULATION' | 'PROPOSED_RELEASE' | 'RECIPIENT_AUXILIARY';

export type V1IdentifierType =
  | 'AADHAAR_LIKE'
  | 'PAN'
  | 'PHONE'
  | 'EMAIL'
  | 'USN_CLUE'
  | 'FREE_TEXT_PHONE'
  | 'FREE_TEXT_EMAIL';

export type ConfidenceLevel = 'HIGH' | 'MEDIUM' | 'LOW';

export type LinkageStatus = 'STRONG_CANDIDATE' | 'NEEDS_REVIEW' | 'WEAK';

export type SchemeDecision = 'AGGREGATE_BROAD' | 'SUPPRESS_SMALL_GROUPS' | 'REMOVE_COLUMN' | 'RETAIN_AS_IS';

export type ReceiptVerdict = 'PASSED_TESTED_SCENARIOS' | 'NEEDS_CHANGES';

export interface ScannedFileMeta {
  fileId: string;
  fileName: string;
  fileType: 'CSV' | 'XLSX';
  role: FileRole;
  rowCount: number;
  columnCount: number;
  sha256: string;
  headers: string[];
}

export interface CreateScanResponse {
  scanId: string;
  status: 'SCANNED' | 'FAILED';
  createdAt: string;
  expiresAt: string;
  processingMode: 'SERVER_SIDE_TEMPORARY_SESSION';
  syntheticBannerNotice: string;
  files: ScannedFileMeta[];
}

export interface ColumnFindingV1 {
  fileName: string;
  columnIndex: number;
  columnName: string;
  misleadingHeader: boolean;
  detectedType: V1IdentifierType;
  confidence: ConfidenceLevel;
  reasons: string[];
  maskedSamples: string[];
  valueHitsCount?: number;
  structuralClue?: string;
}

export interface FindingsResponse {
  scanId: string;
  totalFlaggedColumns: number;
  findings: ColumnFindingV1[];
  remarksHitsCount: number;
  usnCluesCount: number;
}

export interface LinkageCandidate {
  linkId: string;
  leftFile: string;
  leftColumn: string;
  rightFile: string;
  rightColumn: string;
  matchedCount: number;
  leftDistinctCount: number;
  rightDistinctCount: number;
  coverageForward: number;
  coverageReverse: number;
  jaccard: number;
  directionLabel: string;
  headerSimilarityScore: number;
  status: LinkageStatus;
  confirmedByUser: boolean | null;
}

export interface LinkageResponse {
  scanId: string;
  candidates: LinkageCandidate[];
}

export interface ConfirmLinkageRequest {
  linkId: string;
  confirmed: boolean;
}

export interface ReplayFilterStep {
  attribute: string;
  value: string;
}

export interface ReplayRequest {
  referenceFileName: string;
  quasiIdentifiers: string[];
  filters: ReplayFilterStep[];
}

export interface ReplayStepResult {
  stepIndex: number;
  label: string;
  remainingCandidates: number;
}

export interface ReplayResponse {
  scanId: string;
  referenceFileName: string;
  totalPopulation: number;
  uniqueCombinationCount: number;
  smallestEquivalenceGroupSize: number;
  steps: ReplayStepResult[];
  note: string;
}

export interface FieldDecision {
  columnName: string;
  action: 'RETAIN' | 'MASK' | 'GENERALIZE_BANDS' | 'REMOVE';
}

export interface PurposeLockRequest {
  targetFileName: string;
  recipient: string;
  purpose: string;
  templateId?: string;
  fieldDecisions: FieldDecision[];
  schemeFlagged: boolean;
  schemeDecision: SchemeDecision;
}

export interface PurposeLockResponse {
  scanId: string;
  targetFileName: string;
  recipient: string;
  purpose: string;
  approvedFields: string[];
  removedFields: string[];
  schemeReviewSummary: string;
}

export interface ReleaseRequest {
  targetFileName: string;
  kThreshold?: number;
}

export interface BeforeAfterComparison {
  beforeDirectIdentifiers: number;
  afterDirectIdentifiers: number;
  beforeJoinPathsToAuxiliary: number;
  afterJoinPathsToAuxiliary: number;
  beforeSmallestGroupSize: number;
  afterSmallestGroupSize: number;
  beforeReplayFinalPool: number;
  afterReplayFinalPool: number;
}

export interface ReleaseReceipt {
  receiptId: string;
  scanId: string;
  releaseId: string;
  generatedAt: string;
  inputFileHashes: Record<string, string>;
  recipient: string;
  purpose: string;
  retainedFields: string[];
  removedFields: string[];
  transformationsApplied: string[];
  rowsInput: number;
  rowsSuppressed: number;
  rowsExported: number;
  suppressionTargetK: number;
  beforeAfter: BeforeAfterComparison;
  testsPerformed: string[];
  testsNotPerformed: string[];
  verdict: ReceiptVerdict;
  limitationStatement: string;
}

export interface ReleaseResponse {
  releaseId: string;
  scanId: string;
  exportFileName: string;
  downloadUrl: string;
  formulaInjectionNeutralized: boolean;
  originalFilesModified: boolean;
  receipt: ReleaseReceipt;
}
