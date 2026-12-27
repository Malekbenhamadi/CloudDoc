import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { ApiService } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import {
  CloudDocument,
  Enrichment,
  ExpenseDocumentSnapshot,
  ExpenseField,
  FieldCorrection,
  ProcessingResult,
  ProcessingStatus
} from '../../core/models';
import { fieldCorrectionKey, isFieldCorrectionAmbiguous, updateCorrectionDraft } from './review-corrections';

interface ReviewItem {
  document: CloudDocument;
  status: ProcessingStatus | null;
  result: ProcessingResult | null;
  enrichment: Enrichment | null;
}

interface NewSummaryField {
  fieldType: string;
  value: string;
}

const ADDABLE_SUMMARY_FIELDS = [
  'VENDOR_NAME',
  'INVOICE_RECEIPT_DATE',
  'INVOICE_RECEIPT_ID',
  'CURRENCY',
  'SUBTOTAL',
  'TAX',
  'TOTAL',
  'AMOUNT_DUE',
  'INVOICE_TOTAL'
];

const MONETARY_FIELDS = new Set([
  'SUBTOTAL',
  'TAX',
  'TOTAL',
  'AMOUNT_DUE',
  'INVOICE_TOTAL',
  'PRICE',
  'UNIT_PRICE'
]);

@Component({
  selector: 'cd-review',
  standalone: true,
  imports: [DatePipe, FormsModule],
  template: `
    <div class="page-heading">
      <div>
        <span class="eyebrow">HUMAN-IN-THE-LOOP</span>
        <h1>Review queue<span class="heading-period">.</span></h1>
        <p>Verify extracted information and make corrections before deciding.</p>
      </div>
      <span class="queue-count"><strong>{{ items().length }}</strong> awaiting review</span>
    </div>

    @if (error()) {
      <div class="alert alert-warning">{{ error() }}</div>
    }

    <section class="panel">
      <div class="panel-heading">
        <div>
          <h3>Needs your attention</h3>
          <p>Documents marked for review by the processing workflow</p>
        </div>
        <button class="btn btn-secondary btn-small" (click)="load()">↻ Refresh</button>
      </div>

      @if (loading()) {
        <div class="loading-state"><span class="spinner"></span> Checking processing status…</div>
      } @else if (items().length === 0) {
        <div class="empty-state">
          <span class="empty-icon">✓</span>
          <strong>You're all caught up</strong>
          <p>There are no documents currently marked for review.</p>
        </div>
      } @else {
        <div class="review-list">
          @for (item of items(); track item.document.id) {
            <article class="review-item">
              <div class="review-file">
                <span class="file-icon">{{ item.document.mimeType === 'application/pdf' ? 'PDF' : 'IMG' }}</span>
                <div>
                  <strong>{{ item.document.originalFilename }}</strong>
                  <small>Uploaded {{ item.document.createdAt | date:'MMM d, y' }} · {{ item.document.documentType }}</small>
                </div>
              </div>
              <div class="review-reason">
                <span class="status-pill status-amber">
                  <i></i>{{ item.status?.status === 'REVIEW_REQUIRED' ? 'Review required' : 'Pending decision' }}
                </span>
                <p>{{ item.status?.lastError || 'Some extracted fields need verification before this document can be approved.' }}</p>
                @if (item.enrichment?.normalizedVendor) {
                  <small>Suggested vendor · {{ item.enrichment?.normalizedVendor }}</small>
                }
              </div>
              <button class="btn btn-secondary btn-small" (click)="select(item)">Inspect document <span>→</span></button>
            </article>
          }
        </div>
      }
    </section>

    @if (selected(); as item) {
      <div class="modal-backdrop" (click)="closeReview()">
        <section class="modal-card review-modal" (click)="$event.stopPropagation()">
          <button class="modal-close" aria-label="Close review" (click)="closeReview()">×</button>
          <span class="eyebrow">DOCUMENT REVIEW</span>
          <h2>{{ item.document.originalFilename }}</h2>
          <p class="modal-intro">
            Compare the extracted fields, save any corrections with a reason, then record a separate review decision.
            The original Textract snapshot is preserved.
          </p>

          @if (error()) {
            <div class="alert alert-warning">{{ error() }}</div>
          }
          @if (correctionMessage()) {
            <div class="alert alert-success">{{ correctionMessage() }}</div>
          }

          @if (item.result; as result) {
            <div class="review-facts">
              <div><small>EXTRACTION STATUS</small><strong>{{ result.textractResultStatus }}</strong></div>
              <div><small>VALIDATION</small><strong>{{ result.validationStatus }}</strong></div>
              <div><small>DECISION</small><strong>{{ result.reviewDecision || 'PENDING' }}</strong></div>
            </div>

            @if (result.validationIssues?.length) {
              <section class="validation-issues" aria-label="Validation issues">
                <h4>Validation findings</h4>
                @for (issue of result.validationIssues; track $index) {
                  <p><strong>{{ issue.field || issue.code || 'Check' }}</strong> · {{ issue.message }}</p>
                }
              </section>
            }

            @if (item.status?.status === 'ENRICHING') {
              <div class="alert alert-warning">Review actions are unavailable until enrichment finishes.</div>
            }

            @for (expense of result.currentResult.expenseDocuments ?? []; track expense.expenseIndex) {
              <section class="expense-review">
                <h4>Expense {{ expense.expenseIndex + 1 }} · Summary fields</h4>
                <div class="field-card">
                  @for (field of expense.summaryFields ?? []; track $index; let fieldIndex = $index) {
                    <div class="editable-field">
                      <span>{{ field.label || field.fieldType }}</span>
                      @if (canEdit(item)) {
                        <input
                          [id]="fieldInputId(expense.expenseIndex, fieldIndex)"
                          [attr.aria-label]="'Correct ' + (field.label || field.fieldType)"
                          [ngModel]="fieldValue(expense.expenseIndex, field)"
                          (ngModelChange)="changeSummaryValue(expense.expenseIndex, field, $event)"
                          [disabled]="saving() || isAmbiguous(expense.summaryFields ?? [], field.fieldType)"
                        >
                        @if (isMonetaryField(field.fieldType)) {
                          <input
                            class="currency-input"
                            maxlength="3"
                            [attr.aria-label]="'Currency for ' + (field.label || field.fieldType)"
                            [ngModel]="fieldCurrency(expense.expenseIndex, field)"
                            (ngModelChange)="changeSummaryCurrency(expense.expenseIndex, field, $event)"
                            [disabled]="saving() || isAmbiguous(expense.summaryFields ?? [], field.fieldType)"
                          >
                        }
                        @if (isAmbiguous(expense.summaryFields ?? [], field.fieldType)) {
                          <small class="field-hint">This field occurs more than once and cannot be targeted unambiguously.</small>
                        }
                      } @else {
                        <strong>{{ field.value || '—' }} {{ field.currencyCode || '' }}</strong>
                      }
                    </div>
                  } @empty {
                    <p class="empty-fields">No summary fields were extracted.</p>
                  }
                </div>

                @if (canEdit(item) && availableSummaryFields(expense).length) {
                  <div class="add-summary-field">
                    <select
                      aria-label="Choose a missing summary field"
                      [ngModel]="newSummaryField(expense.expenseIndex).fieldType"
                      (ngModelChange)="setNewSummaryFieldType(expense.expenseIndex, $event)"
                      [disabled]="saving()"
                    >
                      <option value="">Add a missing summary field…</option>
                      @for (fieldType of availableSummaryFields(expense); track fieldType) {
                        <option [value]="fieldType">{{ fieldType.replaceAll('_', ' ') }}</option>
                      }
                    </select>
                    <input
                      aria-label="Value for the missing summary field"
                      [ngModel]="newSummaryField(expense.expenseIndex).value"
                      (ngModelChange)="setNewSummaryFieldValue(expense.expenseIndex, $event)"
                      placeholder="Enter value"
                      [disabled]="saving()"
                    >
                    <button class="btn btn-secondary btn-small" [disabled]="saving()" (click)="addSummaryField(expense.expenseIndex)">Add field</button>
                  </div>
                }

                @for (group of expense.lineItemGroups ?? []; track group.groupIndex) {
                  <section class="line-item-group">
                    <h4>Line items · Group {{ group.groupIndex + 1 }}</h4>
                    @for (lineItem of group.lineItems ?? []; track $index; let lineItemIndex = $index) {
                      <div class="line-item-card">
                        <strong>Item {{ lineItemIndex + 1 }}</strong>
                        <div class="field-card">
                          @for (field of lineItem; track $index; let fieldIndex = $index) {
                            <div class="editable-field">
                              <span>{{ field.label || field.fieldType }}</span>
                              @if (canEdit(item)) {
                                <input
                                  [id]="lineItemInputId(expense.expenseIndex, group.groupIndex, lineItemIndex, fieldIndex)"
                                  [attr.aria-label]="'Correct line item ' + (field.label || field.fieldType)"
                                  [ngModel]="lineItemValue(expense.expenseIndex, group.groupIndex, lineItemIndex, field)"
                                  (ngModelChange)="changeLineItemValue(expense.expenseIndex, group.groupIndex, lineItemIndex, field, $event)"
                                  [disabled]="saving() || isAmbiguous(lineItem, field.fieldType)"
                                >
                                @if (isMonetaryField(field.fieldType)) {
                                  <input
                                    class="currency-input"
                                    maxlength="3"
                                    [attr.aria-label]="'Currency for line item ' + (field.label || field.fieldType)"
                                    [ngModel]="lineItemCurrency(expense.expenseIndex, group.groupIndex, lineItemIndex, field)"
                                    (ngModelChange)="changeLineItemCurrency(expense.expenseIndex, group.groupIndex, lineItemIndex, field, $event)"
                                    [disabled]="saving() || isAmbiguous(lineItem, field.fieldType)"
                                  >
                                }
                                @if (isAmbiguous(lineItem, field.fieldType)) {
                                  <small class="field-hint">This field occurs more than once in the item and cannot be targeted unambiguously.</small>
                                }
                              } @else {
                                <strong>{{ field.value || '—' }} {{ field.currencyCode || '' }}</strong>
                              }
                            </div>
                          }
                        </div>
                      </div>
                    }
                  </section>
                }
              </section>
            }

            @if (canEdit(item)) {
              <section class="correction-panel">
                <h4>Pending corrections <span class="count-badge">{{ corrections().length }}</span></h4>
                @if (corrections().length) {
                  <ul>
                    @for (correction of corrections(); track correctionKey(correction)) {
                      <li>
                        {{ correctionLocation(correction) }} · {{ correction.fieldType.replaceAll('_', ' ') }}:
                        {{ correction.value }} {{ correction.currencyCode || '' }}
                        <button
                          type="button"
                          class="remove-correction"
                          [attr.aria-label]="'Remove correction for ' + correction.fieldType"
                          [disabled]="saving()"
                          (click)="removeCorrection(correction)"
                        >Remove</button>
                      </li>
                    }
                  </ul>
                } @else {
                  <p class="correction-help">Edit extracted fields above or add a missing summary field.</p>
                }
                <label for="correction-reason">Reason for these corrections</label>
                <textarea
                  id="correction-reason"
                  [(ngModel)]="correctionReason"
                  rows="2"
                  maxlength="1000"
                  placeholder="Explain what you verified against the source document"
                  [disabled]="saving()"
                ></textarea>
                <button
                  class="btn btn-secondary"
                  [disabled]="saving() || !corrections().length || !correctionReason.trim()"
                  (click)="saveCorrections()"
                >
                  {{ saving() ? 'Saving corrections…' : 'Save corrections' }}
                </button>
              </section>
            }

            @if (canReview && result.reviewDecision === 'PENDING' && item.status?.status !== 'ENRICHING') {
              <section class="decision-panel">
                <label for="decision-reason">Review decision reason</label>
                <textarea
                  id="decision-reason"
                  [(ngModel)]="decisionReason"
                  rows="2"
                  maxlength="1000"
                  placeholder="Explain your approval or rejection"
                  [disabled]="saving()"
                ></textarea>
                <div class="modal-actions">
                  <button class="btn btn-secondary" (click)="closeReview()">Close</button>
                  <button class="btn btn-danger" [disabled]="saving() || !decisionReason.trim()" (click)="decide('REJECT')">Reject</button>
                  <button
                    class="btn btn-primary"
                    [disabled]="saving() || !decisionReason.trim() || result.validationStatus === 'INVALID'"
                    (click)="decide('APPROVE')"
                  >Approve <span>→</span></button>
                </div>
              </section>
            } @else if (result.reviewDecision !== 'PENDING') {
              <p class="decision-recorded">A final review decision has already been recorded.</p>
            }
          } @else {
            <div class="loading-state">Extraction result is not available yet.</div>
          }
        </section>
      </div>
    }
  `
})
export class ReviewComponent {
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);

  readonly items = signal<ReviewItem[]>([]);
  readonly loading = signal(true);
  readonly error = signal('');
  readonly selected = signal<ReviewItem | null>(null);
  readonly saving = signal(false);
  readonly correctionMessage = signal('');
  readonly corrections = signal<FieldCorrection[]>([]);

  correctionReason = '';
  decisionReason = '';
  private readonly newSummaryFields = signal<Record<number, NewSummaryField>>({});

  get companyId(): string {
    return this.auth.activeMembership()?.companyId ?? '';
  }

  get canReview(): boolean {
    return this.auth.hasRole(['COMPANY_ADMIN', 'REVIEWER']);
  }

  constructor() {
    this.load();
  }

  load(): void {
    if (!this.companyId) {
      this.loading.set(false);
      return;
    }

    this.loading.set(true);
    this.error.set('');
    this.api.listDocuments(this.companyId).subscribe({
      next: documents => {
        const uploaded = documents.filter(document => document.status === 'UPLOADED');
        const statusCalls = uploaded.map(document =>
          this.api.getStatus(this.companyId, document.id).pipe(catchError(() => of(null)))
        );
        forkJoin(statusCalls.length ? statusCalls : [of(null)]).subscribe({
          next: statuses => {
            const candidates = uploaded
              .map((document, index) => ({
                document,
                status: statuses[index] as ProcessingStatus | null
              }))
              .filter(item => item.status?.status === 'REVIEW_REQUIRED' || item.status?.reviewDecision === 'PENDING');

            if (!candidates.length) {
              this.items.set([]);
              this.loading.set(false);
              return;
            }

            forkJoin(candidates.map(item => forkJoin({
              result: this.api.getResult(this.companyId, item.document.id).pipe(catchError(() => of(null))),
              enrichment: this.api.getEnrichment(this.companyId, item.document.id).pipe(catchError(() => of(null)))
            }))).subscribe({
              next: details => {
                this.items.set(candidates.map((item, index) => ({
                  ...item,
                  result: details[index].result,
                  enrichment: details[index].enrichment
                })));
                this.loading.set(false);
              },
              error: () => {
                this.error.set('Unable to load review details. Please refresh and try again.');
                this.loading.set(false);
              }
            });
          },
          error: () => {
            this.error.set('Unable to load processing statuses. Please refresh and try again.');
            this.loading.set(false);
          }
        });
      },
      error: () => {
        this.error.set('Unable to load the review queue. Please refresh and try again.');
        this.loading.set(false);
      }
    });
  }

  select(item: ReviewItem): void {
    this.error.set('');
    this.correctionMessage.set('');
    this.corrections.set([]);
    this.correctionReason = '';
    this.decisionReason = '';
    this.newSummaryFields.set({});
    this.selected.set(item);
  }

  closeReview(): void {
    if (!this.saving()) {
      this.selected.set(null);
    }
  }

  canEdit(item: ReviewItem): boolean {
    return this.canReview
      && item.result?.reviewDecision === 'PENDING'
      && item.status?.status !== 'ENRICHING';
  }

  isAmbiguous(fields: readonly ExpenseField[], fieldType: string): boolean {
    return isFieldCorrectionAmbiguous(fields, fieldType);
  }

  isMonetaryField(fieldType: string): boolean {
    return MONETARY_FIELDS.has(fieldType.toUpperCase());
  }

  fieldValue(expenseIndex: number, field: ExpenseField): string {
    return this.draft(expenseIndex, field.fieldType)?.value ?? field.value ?? '';
  }

  fieldCurrency(expenseIndex: number, field: ExpenseField): string {
    return this.draft(expenseIndex, field.fieldType)?.currencyCode ?? field.currencyCode ?? '';
  }

  lineItemValue(expenseIndex: number, groupIndex: number, lineItemIndex: number, field: ExpenseField): string {
    return this.draft(expenseIndex, field.fieldType, groupIndex, lineItemIndex)?.value ?? field.value ?? '';
  }

  lineItemCurrency(expenseIndex: number, groupIndex: number, lineItemIndex: number, field: ExpenseField): string {
    return this.draft(expenseIndex, field.fieldType, groupIndex, lineItemIndex)?.currencyCode ?? field.currencyCode ?? '';
  }

  changeSummaryValue(expenseIndex: number, field: ExpenseField, value: string): void {
    this.setFieldDraft(
      expenseIndex,
      field,
      value,
      undefined,
      undefined,
      this.currencyBaseline(field)
    );
  }

  changeSummaryCurrency(expenseIndex: number, field: ExpenseField, value: string): void {
    this.changeCurrency(expenseIndex, field, value);
  }

  changeLineItemValue(
    expenseIndex: number,
    groupIndex: number,
    lineItemIndex: number,
    field: ExpenseField,
    value: string
  ): void {
    this.setFieldDraft(
      expenseIndex,
      field,
      value,
      groupIndex,
      lineItemIndex,
      this.currencyBaseline(field)
    );
  }

  changeLineItemCurrency(
    expenseIndex: number,
    groupIndex: number,
    lineItemIndex: number,
    field: ExpenseField,
    value: string
  ): void {
    this.changeCurrency(expenseIndex, field, value, groupIndex, lineItemIndex);
  }

  availableSummaryFields(expense: ExpenseDocumentSnapshot): string[] {
    const existing = new Set((expense.summaryFields ?? []).map(field => field.fieldType.toUpperCase()));
    const pending = new Set(this.corrections()
      .filter(correction => correction.expenseIndex === expense.expenseIndex
        && correction.lineItemGroupIndex === undefined)
      .map(correction => correction.fieldType.toUpperCase()));
    return ADDABLE_SUMMARY_FIELDS.filter(fieldType => !existing.has(fieldType) && !pending.has(fieldType));
  }

  newSummaryField(expenseIndex: number): NewSummaryField {
    return this.newSummaryFields()[expenseIndex] ?? { fieldType: '', value: '' };
  }

  setNewSummaryFieldType(expenseIndex: number, fieldType: string): void {
    this.updateNewSummaryField(expenseIndex, { fieldType });
  }

  setNewSummaryFieldValue(expenseIndex: number, value: string): void {
    this.updateNewSummaryField(expenseIndex, { value });
  }

  addSummaryField(expenseIndex: number): void {
    const field = this.newSummaryField(expenseIndex);
    if (!field.fieldType || !field.value.trim()) {
      this.error.set('Choose a field and enter its value before adding it.');
      return;
    }

    this.corrections.update(drafts => updateCorrectionDraft(
      drafts,
      { expenseIndex, fieldType: field.fieldType, value: field.value },
      ''
    ));
    this.newSummaryFields.update(fields => ({ ...fields, [expenseIndex]: { fieldType: '', value: '' } }));
    this.error.set('');
    this.correctionMessage.set('');
  }

  correctionKey(correction: FieldCorrection): string {
    return fieldCorrectionKey(correction);
  }

  removeCorrection(correction: FieldCorrection): void {
    const key = fieldCorrectionKey(correction);
    this.corrections.update(drafts => drafts.filter(draft => fieldCorrectionKey(draft) !== key));
    this.error.set('');
    this.correctionMessage.set('');
  }

  correctionLocation(correction: FieldCorrection): string {
    if (correction.lineItemGroupIndex !== undefined && correction.lineItemIndex !== undefined) {
      return `Expense ${correction.expenseIndex + 1}, item ${correction.lineItemIndex + 1}`;
    }
    return `Expense ${correction.expenseIndex + 1}`;
  }

  saveCorrections(): void {
    const item = this.selected();
    if (!item || !item.result || !this.canEdit(item)) {
      return;
    }
    if (!this.corrections().length || !this.correctionReason.trim()) {
      this.error.set('Add a correction and provide a reason before saving.');
      return;
    }

    this.saving.set(true);
    this.error.set('');
    this.correctionMessage.set('');
    this.api.saveCorrections(
      this.companyId,
      item.document.id,
      this.corrections(),
      this.correctionReason.trim()
    ).subscribe({
      next: result => {
        const updated = { ...item, result };
        this.selected.set(updated);
        this.items.update(items => items.map(existing =>
          existing.document.id === item.document.id ? updated : existing
        ));
        this.corrections.set([]);
        this.correctionReason = '';
        this.correctionMessage.set('Corrections saved and validation has been rerun.');
        this.saving.set(false);
      },
      error: error => {
        this.error.set(error?.error?.message || 'Corrections could not be saved. Check the fields and try again.');
        this.saving.set(false);
      }
    });
  }

  decide(action: 'APPROVE' | 'REJECT'): void {
    const item = this.selected();
    if (!item
        || !item.result
        || !this.canReview
        || item.result.reviewDecision !== 'PENDING'
        || item.status?.status === 'ENRICHING'
        || !this.decisionReason.trim()) {
      this.error.set('A review decision reason is required.');
      return;
    }

    this.saving.set(true);
    this.error.set('');
    this.api.decideReview(this.companyId, item.document.id, action, this.decisionReason.trim()).subscribe({
      next: () => {
        this.selected.set(null);
        this.saving.set(false);
        this.load();
      },
      error: error => {
        this.error.set(error?.error?.message || 'The review decision could not be saved.');
        this.saving.set(false);
      }
    });
  }

  fieldInputId(expenseIndex: number, fieldIndex: number): string {
    return `summary-${expenseIndex}-${fieldIndex}`;
  }

  lineItemInputId(expenseIndex: number, groupIndex: number, lineItemIndex: number, fieldIndex: number): string {
    return `line-${expenseIndex}-${groupIndex}-${lineItemIndex}-${fieldIndex}`;
  }

  private changeCurrency(
    expenseIndex: number,
    field: ExpenseField,
    value: string,
    groupIndex?: number,
    lineItemIndex?: number
  ): void {
    const enteredCurrency = value.trim().toUpperCase();
    const currencyCode = enteredCurrency || field.currencyCode || undefined;
    this.setFieldDraft(
      expenseIndex,
      field,
      this.currentValue(expenseIndex, field, groupIndex, lineItemIndex),
      groupIndex,
      lineItemIndex,
      this.currencyBaseline(field),
      currencyCode
    );
  }

  private setFieldDraft(
    expenseIndex: number,
    field: ExpenseField,
    value: string,
    groupIndex?: number,
    lineItemIndex?: number,
    originalCurrencyCode?: string,
    currencyCode?: string
  ): void {
    const correction: FieldCorrection = {
      expenseIndex,
      fieldType: field.fieldType,
      value,
      ...(this.isMonetaryField(field.fieldType) && (currencyCode ?? originalCurrencyCode)
        ? { currencyCode: currencyCode ?? originalCurrencyCode }
        : {}),
      ...(groupIndex === undefined ? {} : { lineItemGroupIndex: groupIndex }),
      ...(lineItemIndex === undefined ? {} : { lineItemIndex })
    };

    this.corrections.update(drafts => updateCorrectionDraft(
      drafts,
      correction,
      field.value ?? '',
      this.isMonetaryField(field.fieldType) ? originalCurrencyCode : undefined
    ));
    this.error.set('');
    this.correctionMessage.set('');
  }

  private currentValue(
    expenseIndex: number,
    field: ExpenseField,
    groupIndex?: number,
    lineItemIndex?: number
  ): string {
    return this.draft(expenseIndex, field.fieldType, groupIndex, lineItemIndex)?.value ?? field.value ?? '';
  }

  private draft(
    expenseIndex: number,
    fieldType: string,
    groupIndex?: number,
    lineItemIndex?: number
  ): FieldCorrection | undefined {
    const key = fieldCorrectionKey({
      expenseIndex,
      fieldType,
      value: '',
      ...(groupIndex === undefined ? {} : { lineItemGroupIndex: groupIndex }),
      ...(lineItemIndex === undefined ? {} : { lineItemIndex })
    });
    return this.corrections().find(correction => fieldCorrectionKey(correction) === key);
  }

  private currencyBaseline(field: ExpenseField): string | undefined {
    return this.isMonetaryField(field.fieldType) ? field.currencyCode ?? undefined : undefined;
  }

  private updateNewSummaryField(expenseIndex: number, change: Partial<NewSummaryField>): void {
    const current = this.newSummaryField(expenseIndex);
    this.newSummaryFields.update(fields => ({
      ...fields,
      [expenseIndex]: { ...current, ...change }
    }));
    this.error.set('');
  }
}
