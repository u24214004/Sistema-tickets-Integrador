/** Mirrors the backend PasswordPolicy so the form can warn before sending. */
export const passwordRule =
  "Entre 8 y 72 caracteres, con al menos una letra y un número.";

export function meetsPolicy(password: string): boolean {
  return (
    password.length >= 8 &&
    password.length <= 72 &&
    /\p{L}/u.test(password) &&
    /\d/.test(password)
  );
}

// No 0/O or 1/l/I, so a password read aloud or copied by hand is not mistyped.
const letters = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ";
const digits = "23456789";

/** 12 random characters from the browser's CSPRNG, always with letters and digits. */
export function generatePassword(length = 12): string {
  const alphabet = letters + digits;
  const random = new Uint32Array(length);
  crypto.getRandomValues(random);
  const chars = [...random].map((n) => alphabet[n % alphabet.length]);
  chars[0] = letters[random[0] % letters.length];
  chars[length - 1] = digits[random[length - 1] % digits.length];
  return chars.join("");
}
