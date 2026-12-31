import "server-only";

import { createClient } from "@supabase/supabase-js";
import { notificationConfig } from "./config";

export const notificationSupabase = createClient(
  notificationConfig.supabase.url,
  notificationConfig.supabase.secretKey,
  {
    auth: {
      autoRefreshToken: false,
      persistSession: false,
      detectSessionInUrl: false,
    },
  }
);