import "server-only";

function requiredEnv(name: string): string {
  const value = process.env[name]?.trim();

  if (!value) {
    throw new Error(`Missing required environment variable: ${name}`);
  }

  return value;
}

export const notificationConfig = {
  supabase: {
    url: requiredEnv("SUPABASE_URL").replace(/\/+$/, ""),
    secretKey: requiredEnv("SUPABASE_SECRET_KEY"),
  },

  firebase: {
    projectId: requiredEnv("FIREBASE_PROJECT_ID"),
    serviceAccountPath: requiredEnv("FIREBASE_SERVICE_ACCOUNT_PATH"),
  },
} as const;