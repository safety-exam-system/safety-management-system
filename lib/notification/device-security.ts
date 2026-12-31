import "server-only";

import {
  createHash,
  randomBytes,
  timingSafeEqual,
} from "node:crypto";

// Generate a cryptographically secure device secret.
export function createDeviceSecret(): string {
  return randomBytes(32).toString("base64url");
}

// Store only the SHA-256 hash in the database.
export function hashDeviceSecret(secret: string): string {
  if (!secret || secret.length > 256) {
    throw new Error("Invalid device secret");
  }

  return createHash("sha256")
    .update(secret, "utf8")
    .digest("hex");
}

// Verify a supplied secret against its stored hash.
export function verifyDeviceSecret(
  secret: string,
  storedHash: string
): boolean {
  if (
    !secret ||
    secret.length > 256 ||
    !/^[a-f0-9]{64}$/i.test(storedHash)
  ) {
    return false;
  }

  const suppliedHash = Buffer.from(
    hashDeviceSecret(secret),
    "hex"
  );

  const expectedHash = Buffer.from(storedHash, "hex");

  return timingSafeEqual(suppliedHash, expectedHash);
}