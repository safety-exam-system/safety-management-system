import { createHash } from "node:crypto";
import { NextRequest, NextResponse } from "next/server";
import { notificationSupabase } from "@/lib/notification/supabase";
import {
  hashDeviceSecret,
  verifyDeviceSecret,
} from "@/lib/notification/device-security";

const EXPECTED_PACKAGE = "app.vercel.ehs_management_system.twa";

function isValidUUID(value: unknown): value is string {
  return (
    typeof value === "string" &&
    /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value)
  );
}

function getRateLimitKey(request: NextRequest): string {
  const realIp = request.headers.get("x-real-ip");
  const forwardedFor = request.headers.get("x-forwarded-for");
  const ip = realIp?.trim() || forwardedFor?.split(",")[0]?.trim() || "unknown";

  return createHash("sha256").update(ip).digest("hex");
}

export async function POST(request: NextRequest) {
  try {
    // Rate limit: 10 requests per 10 minutes per IP key.
    const keyHash = getRateLimitKey(request);

    const { data: allowed, error: rateLimitError } =
      await notificationSupabase.rpc(
        "check_notification_registration_limit",
        {
          p_key_hash: keyHash,
          p_limit: 10,
          p_window_seconds: 600,
        }
      );

    if (rateLimitError) {
      console.error("Registration rate limit check failed:", rateLimitError);
      return NextResponse.json(
        { success: false, message: "Registration temporarily unavailable" },
        { status: 503, headers: { "Cache-Control": "no-store" } }
      );
    }

    if (allowed !== true) {
      return NextResponse.json(
        { success: false, message: "Too many registration attempts. Try again later." },
        {
          status: 429,
          headers: {
            "Cache-Control": "no-store",
            "Retry-After": "600",
          },
        }
      );
    }

    const body: unknown = await request.json().catch(() => null);

    if (!body || typeof body !== "object" || Array.isArray(body)) {
      return NextResponse.json(
        { success: false, message: "Invalid request body" },
        { status: 400 }
      );
    }

    const data = body as Record<string, unknown>;

    const installationId = data.installation_id;
    const deviceSecret = data.device_secret;
    const fcmToken = data.fcm_token;
    const appPackage = data.app_package;
    const deviceName = data.device_name;

    if (!isValidUUID(installationId)) {
      return NextResponse.json(
        { success: false, message: "Invalid installation ID" },
        { status: 400 }
      );
    }

    if (
      typeof deviceSecret !== "string" ||
      deviceSecret.length < 32 ||
      deviceSecret.length > 256
    ) {
      return NextResponse.json(
        { success: false, message: "Invalid device secret" },
        { status: 400 }
      );
    }

    if (
      typeof fcmToken !== "string" ||
      fcmToken.trim().length < 20 ||
      fcmToken.length > 4096
    ) {
      return NextResponse.json(
        { success: false, message: "Invalid FCM token" },
        { status: 400 }
      );
    }

    if (appPackage !== EXPECTED_PACKAGE) {
      return NextResponse.json(
        { success: false, message: "Unauthorized app package" },
        { status: 403 }
      );
    }

    if (
      deviceName !== undefined &&
      deviceName !== null &&
      (typeof deviceName !== "string" || deviceName.length > 200)
    ) {
      return NextResponse.json(
        { success: false, message: "Invalid device name" },
        { status: 400 }
      );
    }

    const secretHash = hashDeviceSecret(deviceSecret);
    const now = new Date().toISOString();

    const { data: existing, error: lookupError } =
      await notificationSupabase
        .from("notification_devices")
        .select("id, device_secret_hash")
        .eq("installation_id", installationId)
        .maybeSingle();

    if (lookupError) {
      throw new Error("Device lookup failed");
    }

    if (existing) {
      if (
        typeof existing.device_secret_hash !== "string" ||
        !verifyDeviceSecret(deviceSecret, existing.device_secret_hash)
      ) {
        return NextResponse.json(
          { success: false, message: "Device identity verification failed" },
          { status: 403 }
        );
      }

      const { data: device, error: updateError } =
        await notificationSupabase
          .from("notification_devices")
          .update({
            fcm_token: fcmToken.trim(),
            platform: "android",
            app_package: EXPECTED_PACKAGE,
            device_name:
              typeof deviceName === "string" ? deviceName.trim() : null,
            is_active: true,
            last_seen_at: now,
            updated_at: now,
          })
          .eq("id", existing.id)
          .select("id, installation_id, platform, is_active")
          .single();

      if (updateError) {
        if (updateError.code === "23505") {
          return NextResponse.json(
            { success: false, message: "FCM token already belongs to another device" },
            { status: 409 }
          );
        }
        throw new Error("Device update failed");
      }

      return NextResponse.json(
        { success: true, message: "Device registration updated", device },
        { headers: { "Cache-Control": "no-store" } }
      );
    }

    const { data: device, error: insertError } =
      await notificationSupabase
        .from("notification_devices")
        .insert({
          installation_id: installationId,
          device_secret_hash: secretHash,
          fcm_token: fcmToken.trim(),
          platform: "android",
          app_package: EXPECTED_PACKAGE,
          device_name:
            typeof deviceName === "string" ? deviceName.trim() : null,
          is_active: true,
          last_seen_at: now,
          updated_at: now,
        })
        .select("id, installation_id, platform, is_active")
        .single();

    if (insertError) {
      if (insertError.code === "23505") {
        return NextResponse.json(
          { success: false, message: "Device or FCM token is already registered" },
          { status: 409 }
        );
      }
      throw new Error("Device registration failed");
    }

    return NextResponse.json(
      { success: true, message: "Device registered successfully", device },
      { headers: { "Cache-Control": "no-store" } }
    );
  } catch (error) {
    console.error("Device registration error:", error);

    return NextResponse.json(
      { success: false, message: "Device registration failed" },
      { status: 500 }
    );
  }
}