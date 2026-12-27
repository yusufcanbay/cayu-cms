/**
 * Two letters of the country, two check digits, 11 to 30 letters or digits (ISO 13616) — the same rule as the server (common/Iban.java).
 * "DE02120300000000202051" ✓, "DE02 1203" ✗ (space, too short).
 */
const FORM = /^[A-Z]{2}\d{2}[A-Z0-9]{11,30}$/;
/** Country and check digits move to the end before counting (ISO 7064 MOD 97-10). */
const HEAD = 4;
const MOD = 97;
/** A right IBAN leaves this rest. */
const REST = 1;
/** Digits for letters: A = 10 … Z = 35. */
const LETTER_RADIX = 36;

/** Form and check digits right; spaces and small letters do not count. */
export function isIban(typed) {
    const iban = typed.replace(/\s/g, '').toUpperCase();
    if (!FORM.test(iban)) {
        return false;
    }
    const digits = [...iban.slice(HEAD), ...iban.slice(0, HEAD)].map(sign => String(parseInt(sign, LETTER_RADIX))).join('');
    // digit by digit: the whole number is too long for JavaScript to count with
    return [...digits].reduce((rest, digit) => Number(`${rest}${digit}`) % MOD, 0) === REST;
}
