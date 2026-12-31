import "server-only";

import { readFileSync } from "node:fs";
import {
  cert,
  getApps,
  initializeApp,
} from "firebase-admin/app";
import { getMessaging } from "firebase-admin/messaging";
import { notificationConfig } from "./config";

const serviceAccount = JSON.parse(
  readFileSync(
    notificationConfig.firebase.serviceAccountPath,
    "utf8"
  )
);

const firebaseApp =
  getApps().find(
    (app) => app.name === "hse-central-notification"
  ) ??
  initializeApp(
    {
      credential: cert(serviceAccount),
      projectId: notificationConfig.firebase.projectId,
    },
    "hse-central-notification"
  );

export const notificationMessaging = getMessaging(firebaseApp);