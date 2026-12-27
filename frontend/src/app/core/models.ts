export type MembershipRole = 'COMPANY_ADMIN' | 'EMPLOYEE' | 'REVIEWER';
export interface AuthResponse { userId: string; email: string; accessToken: string; tokenType: string; expiresIn: number; }
export interface Membership { companyId: string; companyName: string; role: MembershipRole; }
export interface UserProfile { id: string; email: string; memberships: Membership[]; }
export type DocumentType = 'INVOICE' | 'RECEIPT';
export type DocumentStatus = 'REGISTERED' | 'UPLOADED';
export interface CloudDocument {
  id: string; companyId: string; originalFilename: string; mimeType: string;
  fileSize: number; documentType: DocumentType; status: DocumentStatus; createdAt: string;
}
export interface UploadTicket { document: CloudDocument; uploadUrl: string; expiresAt: string; requiredHeaders: Record<string, string>; }
export type ProcessingState = 'QUEUED' | 'PROCESSING' | 'VALIDATING' | 'ENRICHING' | 'COMPLETED' | 'REVIEW_REQUIRED' | 'FAILED' | 'REJECTED';
export interface ProcessingStatus {
  processingJobId: string; companyId: string; documentId: string; status: ProcessingState;
  enrichmentStatus: 'NOT_STARTED' | 'PENDING' | 'COMPLETED' | 'FAILED';
  textractSubmissionStatus: 'NOT_STARTED' | 'SUBMITTED';
  textractResultStatus: 'PENDING' | 'SUCCEEDED' | 'PARTIAL_SUCCESS' | 'FAILED';
  validationStatus: 'VALID' | 'REVIEW_REQUIRED' | 'INVALID' | null;
  reviewDecision: 'PENDING' | 'APPROVED' | 'REJECTED' | null;
  lastError: string | null; createdAt: string; statusChangedAt: string;
}
export interface ValidationIssue { code?: string; field?: string; message?: string; severity?: string; [key: string]: unknown; }
export interface ProcessingResult {
  resultId: string; companyId: string; documentId: string; textractJobId: string;
  textractResultStatus: string; validationStatus: string; validationIssues: ValidationIssue[];
  reviewDecision: string; originalTextractResult: unknown; currentResult: TextractSnapshot;
  createdAt: string; reviewedAt: string | null; reviewedBy: string | null;
}
export interface TextractSnapshot {
  modelVersion?: string; pageCount?: number; expenseDocuments?: ExpenseDocumentSnapshot[];
  [key: string]: unknown;
}
export interface ExpenseDocumentSnapshot {
  expenseIndex: number; summaryFields: ExpenseField[]; lineItemGroups: LineItemGroup[]; blocks?: unknown[];
  [key: string]: unknown;
}
export interface ExpenseField {
  fieldType: string; label?: string | null; value?: string | null; currencyCode?: string | null;
  [key: string]: unknown;
}
export interface LineItemGroup { groupIndex: number; lineItems: ExpenseField[][]; [key: string]: unknown; }
export interface ReviewAudit { id: string; actorSubject: string; action: string; reason: string; previousResult: unknown; newResult: unknown; createdAt: string; }
export interface FieldCorrection {
  expenseIndex: number;
  fieldType: string;
  value: string;
  currencyCode?: string;
  lineItemGroupIndex?: number;
  lineItemIndex?: number;
}
export interface Enrichment {
  resultId: string; documentId: string; status: string; category: string | null;
  normalizedVendor: string | null; summary: string | null; modelId: string | null; createdAt: string;
}
export interface CurrencyAmount { currency: string; amount: number; }
export interface CategorySummary { category: string; expenseCount: number; amountByCurrency: CurrencyAmount[]; }
export interface MonthlyTrend { month: string; currency: string; amount: number; }
export interface Analytics {
  from: string; to: string; totalUploadedDocuments: number; successfullyProcessedDocuments: number;
  documentsRequiringReview: number; failedProcessingJobs: number; recordedExpenseCount: number;
  totalRecordedExpenses: CurrencyAmount[]; expensesByCategory: CategorySummary[];
  monthlyExpenseTrends: MonthlyTrend[]; averageProcessingTimeSeconds: number | null;
}