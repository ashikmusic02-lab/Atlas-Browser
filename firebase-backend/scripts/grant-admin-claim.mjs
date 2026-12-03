// Operator-only script to assign or revoke the verified Firebase Auth custom claim { admin: true }.
// Run securely by the project owner with GOOGLE_APPLICATION_CREDENTIALS configured; never ship in client apps.
import { initializeApp, applicationDefault } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";

const [, , emailArg, modeArg = "grant"] = process.argv;

if (!emailArg) {
  console.error("Usage: node grant-admin-claim.mjs <admin-user-email> [grant|revoke]");
  process.exit(1);
}

initializeApp({ credential: applicationDefault() });

const auth = getAuth();
const user = await auth.getUserByEmail(emailArg);
const grant = modeArg !== "revoke";

await auth.setCustomUserClaims(user.uid, grant ? { admin: true } : {});
console.log(
  `Successfully ${grant ? "granted" : "revoked"} admin custom claim for ${user.email} (uid=${user.uid}). User must refresh ID token.`
);
