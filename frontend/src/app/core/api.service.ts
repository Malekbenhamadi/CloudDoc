import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../environments/environment';
import { Analytics, CloudDocument, DocumentStatus, DocumentType, Enrichment, FieldCorrection, ProcessingResult, ProcessingStatus, ReviewAudit, UploadTicket } from './models';

@Injectable({ providedIn: 'root' })
export class ApiService {
  constructor(private readonly http: HttpClient) {}
  private docBase(companyId: string): string { return `${environment.api.documents}/api/v1/companies/${companyId}/documents`; }
  private processingBase(companyId: string, documentId: string): string { return `${environment.api.processing}/api/v1/companies/${companyId}/documents/${documentId}`; }

  listDocuments(companyId: string, filters: { from?: string; to?: string; status?: DocumentStatus | ''; type?: DocumentType | '' } = {}) {
    let params = new HttpParams();
    if (filters.from) params = params.set('from', filters.from);
    if (filters.to) params = params.set('to', filters.to);
    if (filters.status) params = params.set('status', filters.status);
    if (filters.type) params = params.set('type', filters.type);
    return this.http.get<CloudDocument[]>(this.docBase(companyId), { params });
  }
  getDocument(companyId: string, documentId: string) { return this.http.get<CloudDocument>(`${this.docBase(companyId)}/${documentId}`); }
  async uploadDocument(companyId: string, file: File, documentType: DocumentType): Promise<CloudDocument> {
    const ticket = await firstValueFrom(this.http.post<UploadTicket>(this.docBase(companyId), {
      originalFilename: file.name, mimeType: file.type, fileSize: file.size, documentType
    }));
    const headers: Record<string, string> = { ...ticket.requiredHeaders };
    if (!Object.keys(headers).some(key => key.toLowerCase() === 'content-type')) headers['Content-Type'] = file.type;
    await firstValueFrom(this.http.put(ticket.uploadUrl, file, { headers, responseType: 'text' }));
    return await firstValueFrom(this.http.post<CloudDocument>(`${this.docBase(companyId)}/${ticket.document.id}/complete-upload`, {}));
  }
  getDownloadUrl(companyId: string, documentId: string) {
    return this.http.get<{ downloadUrl: string; expiresAt: string }>(`${this.docBase(companyId)}/${documentId}/download`);
  }
  deleteDocument(companyId: string, documentId: string) { return this.http.delete<void>(`${this.docBase(companyId)}/${documentId}`); }
  getStatus(companyId: string, documentId: string) { return this.http.get<ProcessingStatus>(`${this.processingBase(companyId, documentId)}/processing-status`); }
  getResult(companyId: string, documentId: string) { return this.http.get<ProcessingResult>(`${this.processingBase(companyId, documentId)}/processing-result`); }
  getEnrichment(companyId: string, documentId: string) {
    return this.http.get<Enrichment>(`${environment.api.enrichment}/api/v1/companies/${companyId}/documents/${documentId}/enrichment`);
  }
  getReviewHistory(companyId: string, documentId: string) { return this.http.get<ReviewAudit[]>(`${this.processingBase(companyId, documentId)}/processing-result/review-history`); }
  saveCorrections(companyId: string, documentId: string, corrections: FieldCorrection[], reason: string) {
    return this.http.patch<ProcessingResult>(`${this.processingBase(companyId, documentId)}/processing-result/corrections`, { corrections, reason });
  }
  decideReview(companyId: string, documentId: string, action: 'APPROVE' | 'REJECT', reason: string) {
    return this.http.post<ProcessingResult>(`${this.processingBase(companyId, documentId)}/processing-result/review`, { action, reason });
  }
  getAnalytics(companyId: string, from?: string, to?: string) {
    let params = new HttpParams();
    if (from) params = params.set('from', from);
    if (to) params = params.set('to', to);
    return this.http.get<Analytics>(`${environment.api.processing}/api/v1/companies/${companyId}/analytics`, { params });
  }
}