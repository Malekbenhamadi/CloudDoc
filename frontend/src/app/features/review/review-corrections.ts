import { ExpenseField, FieldCorrection } from '../../core/models';

export function fieldCorrectionKey(correction: FieldCorrection): string {
  return [
    correction.expenseIndex,
    correction.lineItemGroupIndex ?? '',
    correction.lineItemIndex ?? '',
    correction.fieldType.toUpperCase()
  ].join(':');
}

export function updateCorrectionDraft(
  drafts: readonly FieldCorrection[],
  correction: FieldCorrection,
  originalValue: string,
  originalCurrencyCode?: string
): FieldCorrection[] {
  const key = fieldCorrectionKey(correction);
  const value = correction.value.trim();
  const currencyCode = correction.currencyCode?.trim().toUpperCase();
  const originalCurrency = originalCurrencyCode?.trim().toUpperCase();
  const unchanged = value === originalValue.trim() && (currencyCode ?? '') === (originalCurrency ?? '');

  if (!value || unchanged) {
    return drafts.filter(draft => fieldCorrectionKey(draft) !== key);
  }

  const updated: FieldCorrection = {
    ...correction,
    value
  };
  if (currencyCode) {
    updated.currencyCode = currencyCode;
  } else {
    delete updated.currencyCode;
  }

  return [...drafts.filter(draft => fieldCorrectionKey(draft) !== key), updated];
}

export function isFieldCorrectionAmbiguous(fields: readonly ExpenseField[], fieldType: string): boolean {
  const normalizedType = fieldType.toUpperCase();
  return fields.filter(field => field.fieldType.toUpperCase() === normalizedType).length > 1;
}
