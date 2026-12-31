import "server-only";

import {
  createRemoteJWKSet,
  jwtVerify,
  type JWTPayload,
} from "jose";

import { notificationSupabase } from "./supabase";

export interface VerifiedProjectToken {
  projectId: string;
  projectKey: string;
  projectName: string;
  userId: string;
  claims: JWTPayload;
}

const jwksCache = new Map<
  string,
  ReturnType<typeof createRemoteJWKSet>
>();

function getJwks(url: string) {
  let jwks = jwksCache.get(url);

  if (!jwks) {
    jwks = createRemoteJWKSet(new URL(url));
    jwksCache.set(url, jwks);
  }

  return jwks;
}

export async function verifyProjectToken(
  projectKey: string,
  token: string
): Promise<VerifiedProjectToken> {
  if (!/^[a-z0-9_-]{1,64}$/.test(projectKey)) {
    throw new Error("Invalid project key");
  }

  if (!token || token.length > 16384) {
    throw new Error("Invalid authorization token");
  }

  const { data: project, error } =
    await notificationSupabase
      .from("notification_projects")
      .select(
        "id, project_key, project_name, auth_issuer, jwks_url, audience, is_active"
      )
      .eq("project_key", projectKey)
      .maybeSingle();

  if (error) {
    throw new Error("Project configuration lookup failed");
  }

  if (!project || !project.is_active) {
    throw new Error("Project is not registered or inactive");
  }

  if (!project.auth_issuer || !project.jwks_url || !project.audience) {
    throw new Error("Project authentication configuration is incomplete");
  }

  const jwks = getJwks(project.jwks_url);

  const { payload } = await jwtVerify(token, jwks, {
    issuer: project.auth_issuer,
    audience: project.audience,
    algorithms: ["ES256"],
  });

  if (
    typeof payload.sub !== "string" ||
    !payload.sub.trim()
  ) {
    throw new Error("Token does not contain a valid user identity");
  }

  if (payload.role !== "authenticated") {
    throw new Error("Token does not have an authenticated role");
  }

  return {
    projectId: project.id,
    projectKey: project.project_key,
    projectName: project.project_name,
    userId: payload.sub,
    claims: payload,
  };
}