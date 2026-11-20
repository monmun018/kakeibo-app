/** Returns whether OCR text supports the merchant value currently shown to the user. */
export function matchesMerchantEvidence(
  extractedText: string | null | undefined,
  value: string | null | undefined,
) {
  const normalize = (text: string | null | undefined) =>
    (text ?? "").normalize("NFKC").trim().toLocaleLowerCase();
  const source = normalize(extractedText);
  return source.length > 0 && source === normalize(value);
}
