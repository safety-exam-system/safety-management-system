import { NextRequest, NextResponse } from "next/server";
import { notificationSupabase } from "@/lib/notification/supabase";
import { verifyProjectToken } from "@/lib/notification/auth";
import { verifyDeviceSecret } from "@/lib/notification/device-security";

function isValidUUID(value: unknown): value is string {
  return (
    typeof value === "string" &&
    /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value)
  );
}

async function processSubscription(
  request: NextRequest,
  action: "subscribe" | "unsubscribe"
) {
  try {
    const authorization = request.headers.get("authorization");
    const match = authorization?.match(/^Bearer\s+(.+)$/i);

    if (!match) {
      return NextResponse.json(
        { success: false, message: "Authorization token required" },
        { status: 401 }
      );
    }

    const body: unknown = await request.json().catch(() => null);

    if (!body || typeof body !== "object") {
      return NextResponse.json(
        { success: false, message: "Invalid request body" },
        { status: 400 }
      );
    }

    const data = body as Record<string, unknown>;

    const projectKey = data.project_key;
    const installationId = data.installation_id;
    const deviceSecret = data.device_secret;

    if (
      typeof projectKey !== "string" ||
      !/^[a-z0-9_-]{1,64}$/.test(projectKey)
    ) {
      return NextResponse.json(
        { success: false, message: "Invalid project key" },
        { status: 400 }
      );
    }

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

    const verified = await verifyProjectToken(
      projectKey,
      match[1].trim()
    );

    const { data: device, error: deviceError } =
      await notificationSupabase
        .from("notification_devices")
        .select("id, device_secret_hash")
        .eq("installation_id", installationId)
        .eq("is_active", true)
        .eq("platform", "android")
        .eq("app_package", "app.vercel.ehs_management_system.twa")
        .maybeSingle();

    if (deviceError) {
      throw new Error("Device lookup failed");
    }

    if (!device) {
      return NextResponse.json(
        { success: false, message: "Active HSE device not found" },
        { status: 404 }
      );
    }

    if (
      typeof device.device_secret_hash !== "string" ||
      !verifyDeviceSecret(deviceSecret, device.device_secret_hash)
    ) {
      return NextResponse.json(
        { success: false, message: "Device identity verification failed" },
        { status: 403 }
      );
    }

    const now = new Date().toISOString();

    if (action === "subscribe") {
      const { error } = await notificationSupabase
        .from("notification_subscriptions")
        .upsert(
          {
            project_id: verified.projectId,
            device_id: device.id,
            external_user_id: verified.userId,
            is_active: true,
            subscribed_at: now,
            unsubscribed_at: null,
            last_verified_at: now,
          },
          {
            onConflict: "project_id,external_user_id,device_id",
          }
        );

      if (error) {
        throw new Error("Subscription database operation failed");
      }

      return NextResponse.json(
        {
          success: true,
          message: "Project subscription activated",
          project_key: verified.projectKey,
        },
        {
          status: 200,
          headers: { "Cache-Control": "no-store" },
        }
      );
    }

    const { error } = await notificationSupabase
      .from("notification_subscriptions")
      .update({
        is_active: false,
        unsubscribed_at: now,
      })
      .eq("project_id", verified.projectId)
      .eq("device_id", device.id)
      .eq("external_user_id", verified.userId)
      .eq("is_active", true);

    if (error) {
      throw new Error("Unsubscription database operation failed");
    }

    return NextResponse.json(
      {
        success: true,
        message: "Project subscription deactivated",
        project_key: verified.projectKey,
      },
      {
        status: 200,
        headers: { "Cache-Control": "no-store" },
      }
    );
  } catch (error) {
    console.error("Project subscription error:", error);

    return NextResponse.json(
      {
        success: false,
        message: "Project subscription request failed",
      },
      { status: 500 }
    );
  }
}

export async function POST(request: NextRequest) {
  return processSubscription(request, "subscribe");
}

export async function DELETE(request: NextRequest) {
  return processSubscription(request, "unsubscribe");
}