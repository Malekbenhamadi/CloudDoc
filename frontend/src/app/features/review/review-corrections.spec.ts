import { describe, expect, it } from 'vitest';
import { ExpenseField, FieldCorrection } from '../../core/models';
import { isFieldCorrectionAmbiguous, updateCorrectionDraft } from './review-corrections';

describe('review correction drafts', () => {
  it('keeps expense and line item coordinates when changing a field', () => {
    const correction: FieldCorrection = {
      expenseIndex: 2,
      fieldType: 'TOTAL',
      value: '125.00',
      currencyCode: 'usd',
      lineItemGroupIndex: 1,
      lineItemIndex: 3
    };

    expect(updateCorrectionDraft([], correction, '100.00', 'USD')).toEqual([{
      ...correction,
      value: '125.00',
      currencyCode: 'USD'
    }]);
  });

  it('removes a draft when the user restores the original value and currency', () => {
    const existing: FieldCorrection[] = [
      { expenseIndex: 0, fieldType: 'TOTAL', value: '125.00', currencyCode: 'USD' }
    ];

    expect(updateCorrectionDraft(
      existing,
      { expenseIndex: 0, fieldType: 'TOTAL', value: '100.00', currencyCode: 'USD' },
      '100.00',
      'USD'
    )).toEqual([]);
  });

  it('marks duplicate field types as ambiguous for the backend correction contract', () => {
    const fields: ExpenseField[] = [
      { fieldType: 'TOTAL', value: '100.00' },
      { fieldType: 'total', value: '120.00' }
    ];

    expect(isFieldCorrectionAmbiguous(fields, 'TOTAL')).toBe(true);
    expect(isFieldCorrectionAmbiguous(fields, 'VENDOR_NAME')).toBe(false);
  });
});
