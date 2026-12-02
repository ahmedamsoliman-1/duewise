#!/usr/bin/env node

import { createHash, createHmac, randomBytes } from "node:crypto";
import { deflateSync } from "node:zlib";
import { existsSync } from "node:fs";
import { mkdir, readFile, rename, rm, writeFile } from "node:fs/promises";
import { homedir } from "node:os";
import { dirname, resolve } from "node:path";
import { spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import { cert, getApps, initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { getStorage } from "firebase-admin/storage";

const rootDir = fileURLToPath(new URL("../", import.meta.url));
const statePath = process.env.DUEWISE_SMOKE_STATE ?? resolve(homedir(), ".omni/tmp/duewise-native-smoke/credentials.json");
const evidenceDir = dirname(statePath);
const args = process.argv.slice(2);
const command = args[0];
const baseArg = args.indexOf("--base");
const baseUrl = (baseArg >= 0 ? args[baseArg + 1] : "http://localhost:3000").replace(/\/$/, "");
const isLocal = new URL(baseUrl).hostname === "localhost" || new URL(baseUrl).hostname === "127.0.0.1";
const results = [];
const differences = [];
const created = { tasks: [], documents: [], subscriptions: [], inventory: [], familyMembers: [], lifeEvents: [], streamItems: [] };
const uploads = new Map();
let mfaCookies = "";

if (existsSync(resolve(rootDir, ".env.local"))) process.loadEnvFile(resolve(rootDir, ".env.local"));
else if (existsSync(resolve(rootDir, ".env"))) process.loadEnvFile(resolve(rootDir, ".env"));

function adminApp() {
  if (getApps().length) return getApps()[0];
  const projectId = process.env.FIREBASE_PROJECT_ID ?? process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID;
  const clientEmail = process.env.FIREBASE_CLIENT_EMAIL;
  const privateKey = process.env.FIREBASE_PRIVATE_KEY?.replace(/\\n/g, "\n");
  if (!projectId || !clientEmail || !privateKey) throw new Error("Firebase Admin environment is incomplete.");
  return initializeApp({ credential: cert({ projectId, clientEmail, privateKey }) });
}

function bucketName() {
  const value = process.env.GCP_STORAGE_BUCKET ?? process.env.FIREBASE_STORAGE_BUCKET ?? process.env.NEXT_PUBLIC_FIREBASE_STORAGE_BUCKET;
  if (!value) throw new Error("Storage bucket environment is missing.");
  return value;
}

async function readState() {
  const state = JSON.parse(await readFile(statePath, "utf8"));
  if (!state.uid || !state.email || !state.password || !state.marker) throw new Error("Disposable smoke state is invalid.");
  return state;
}

async function saveState(state) {
  await mkdir(evidenceDir, { recursive: true, mode: 0o700 });
  await writeFile(statePath, `${JSON.stringify(state, null, 2)}\n`, { mode: 0o600 });
}

async function saveJson(name, value) {
  await mkdir(evidenceDir, { recursive: true, mode: 0o700 });
  const path = resolve(evidenceDir, name);
  await writeFile(path, `${JSON.stringify(value, null, 2)}\n`, { mode: 0o600 });
  return path;
}

async function provision() {
  if (existsSync(statePath)) throw new Error(`Refusing to create a second account: ${statePath} already exists.`);
  const marker = `duewise-native-smoke-${Date.now()}-${randomBytes(4).toString("hex")}`;
  const email = `${marker}@example.com`;
  const password = `${randomBytes(30).toString("base64url")}-Dw9!`;
  const user = await getAuth(adminApp()).createUser({ email, password, displayName: `Native Smoke ${marker.slice(-12)}`, emailVerified: false });
  const temporary = `${statePath}.tmp`;
  await mkdir(evidenceDir, { recursive: true, mode: 0o700 });
  await writeFile(temporary, `${JSON.stringify({ uid: user.uid, email, password, marker, createdAt: new Date().toISOString() })}\n`, { mode: 0o600 });
  await rename(temporary, statePath);
  console.log(JSON.stringify({ provisioned: true, uid: user.uid, email, marker, credentialFile: statePath, mode: "600" }, null, 2));
}

async function rotatePassword() {
  const state = await readState();
  const password = `${randomBytes(30).toString("base64url")}-Dw9!`;
  await getAuth(adminApp()).updateUser(state.uid, { password });
  await writeFile(statePath, `${JSON.stringify({ ...state, password, rotatedAt: new Date().toISOString() })}\n`, { mode: 0o600 });
  console.log(JSON.stringify({ rotated: true, uid: state.uid, credentialFile: statePath, mode: "600" }));
}

async function firebaseToken(state) {
  const apiKey = process.env.NEXT_PUBLIC_FIREBASE_API_KEY;
  if (!apiKey) throw new Error("NEXT_PUBLIC_FIREBASE_API_KEY is missing.");
  const response = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${apiKey}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email: state.email, password: state.password, returnSecureToken: true }),
  });
  const body = await response.json();
  if (!response.ok || !body.idToken || body.localId !== state.uid) throw new Error(`Firebase password sign-in failed (${response.status}).`);
  return body.idToken;
}

function generateTotpCode(secret, now = Date.now(), drift = 0) {
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  const normalized = secret.toUpperCase().replace(/[^A-Z2-7]/g, "");
  let bits = "";
  for (const char of normalized) bits += alphabet.indexOf(char).toString(2).padStart(5, "0");
  const bytes = [];
  for (let index = 0; index + 8 <= bits.length; index += 8) bytes.push(parseInt(bits.slice(index, index + 8), 2));
  const counter = Math.floor(now / 1000 / 30) + drift;
  const buffer = Buffer.alloc(8);
  buffer.writeBigUInt64BE(BigInt(counter));
  const hmac = createHmac("sha1", Buffer.from(bytes)).update(buffer).digest();
  const offset = hmac[hmac.length - 1] & 0x0f;
  const binary = ((hmac[offset] & 0x7f) << 24) | ((hmac[offset + 1] & 0xff) << 16) | ((hmac[offset + 2] & 0xff) << 8) | (hmac[offset + 3] & 0xff);
  return String(binary % 1_000_000).padStart(6, "0");
}

function invalidTotpCode(secret) {
  const valid = new Set([-1, 0, 1].map((drift) => generateTotpCode(secret, Date.now(), drift)));
  let candidate = generateTotpCode(secret);
  while (valid.has(candidate)) candidate = String((Number(candidate) + 1) % 1_000_000).padStart(6, "0");
  return candidate;
}

async function remoteMfaStatus(token) {
  const response = await fetch("https://duewise.aamsdn.space/api/mfa/status", { headers: { Authorization: `Bearer ${token}` } });
  const body = await response.json().catch(() => null);
  return { status: response.status, enabled: body?.data?.enabled, verified: body?.data?.verified };
}

async function mfaEnroll() {
  const state = await readState();
  assert(isLocal, "mfa-enroll requires the local BFF; use --base http://localhost:3000.");
  assert(!state.mfaEnrolledAt, "TOTP MFA is already enrolled for this disposable account.");
  const token = await firebaseToken(state);
  const before = (await api(token, "GET", "/api/mfa/status", 200)).data;
  assert(before.enabled === false && before.verified === true, "The fresh account did not start with MFA disabled.");
  const setup = (await api(token, "POST", "/api/mfa/setup", 200, {})).data;
  assert(typeof setup.secret === "string" && /^[A-Z2-7]+$/.test(setup.secret), "The setup response did not contain a valid base32 secret.");
  await saveState({ ...state, totpSecret: setup.secret, mfaSetupAt: new Date().toISOString() });
  const verification = (await api(token, "POST", "/api/mfa/verify", 200, { code: generateTotpCode(setup.secret), rememberDevice: false })).data;
  assert(verification.enabled === true && verification.verified === true, "The local genuine TOTP verification was not accepted.");
  const localUnverifiedAfter = await fetch(`${baseUrl}/api/mfa/status`, { headers: { Authorization: `Bearer ${token}` } }).then(async (response) => ({ status: response.status, ...(await response.json())?.data }));
  const productionAfter = await remoteMfaStatus(token);
  assert(localUnverifiedAfter.status === 200 && localUnverifiedAfter.enabled === true && localUnverifiedAfter.verified === false, "A fresh local request did not require MFA after enrollment.");
  assert(productionAfter.status === 200 && productionAfter.enabled === true && productionAfter.verified === false, "Production MFA status did not expose enabled-but-unverified state.");
  await saveState({ ...state, totpSecret: setup.secret, mfaSetupAt: new Date().toISOString(), mfaEnrolledAt: new Date().toISOString() });
  const release = JSON.parse(await readFile(resolve(rootDir, "lib/mobile/release.json"), "utf8"));
  const report = { uid: state.uid, before: { enabled: before.enabled, verified: before.verified }, verification: { status: 200, enabled: verification.enabled, verified: verification.verified }, localUnverifiedAfter, productionAfter, artifact: `android/app/build/outputs/apk/release/duewise-${release.versionName}-release.apk`, completedAt: new Date().toISOString(), secretOrCodeRecorded: false };
  const path = await saveJson("90-mfa-enrollment.json", report);
  console.log(JSON.stringify({ enrolled: true, uid: state.uid, local: localUnverifiedAfter, production: productionAfter, report: path }, null, 2));
}

function xmlAttribute(value) {
  return value.replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;");
}

function nativeContext() {
  const serialArg = args.indexOf("--device");
  const serial = serialArg >= 0 ? args[serialArg + 1] : process.env.ANDROID_SERIAL;
  assert(serial, "Use --device SERIAL or ANDROID_SERIAL to choose an Android device.");
  const adb = process.env.ADB ?? resolve(process.env.ANDROID_HOME ?? resolve(homedir(), "Library/Android/sdk"), "platform-tools/adb");
  assert(existsSync(adb), "ADB was not found; set ADB or ANDROID_HOME.");
  const pause = (milliseconds) => new Promise((resolvePause) => setTimeout(resolvePause, milliseconds));
  const run = (...commandArgs) => {
    const result = spawnSync(adb, ["-s", serial, ...commandArgs], { encoding: "utf8", stdio: ["ignore", "pipe", "ignore"], timeout: 15000, maxBuffer: 2 * 1024 * 1024 });
    if (result.error || result.status !== 0) throw new Error(`Native smoke ADB command failed (status ${result.status}).`);
    return result.stdout;
  };
  const hierarchy = () => {
    const dump = spawnSync(adb, ["-s", serial, "exec-out", "uiautomator", "dump", "/dev/tty"], { encoding: "utf8", timeout: 15000 });
    if (dump.error || dump.status !== 0 || !dump.stdout?.includes("<hierarchy")) throw new Error("Could not inspect the native UI hierarchy.");
    return dump.stdout;
  };
  const nodes = () => hierarchy().match(/<node\b[^>]*>/g) ?? [];
  const clickableTarget = (predicate) => {
    const stack = [];
    for (const token of hierarchy().match(/<node\b[^>]*>|<\/node>/g) ?? []) {
      if (token === "</node>") {
        stack.pop();
        continue;
      }
      if (predicate(token)) {
        const target = [token, ...stack].reverse().find((parent) => /clickable="true"/.test(parent) && /enabled="true"/.test(parent));
        if (target) return target;
      }
      // A self-closing node is a leaf, not a parent of the nodes that follow it.
      if (!token.endsWith("/>")) stack.push(token);
    }
    return undefined;
  };
  const controlState = (predicate) => {
    const stack = [];
    for (const token of hierarchy().match(/<node\b[^>]*>|<\/node>/g) ?? []) {
      if (token === "</node>") {
        stack.pop();
        continue;
      }
      if (predicate(token)) {
        const target = [token, ...stack].reverse().find((parent) => /enabled="false"/.test(parent) || (/clickable="true"/.test(parent) && /enabled="true"/.test(parent)));
        if (target) {
          const attribute = (name) => target.match(new RegExp(`\\b${name}="([^"]*)"`))?.[1] ?? "";
          return { enabled: attribute("enabled") === "true", clickable: attribute("clickable") === "true", bounds: attribute("bounds") };
        }
      }
      if (!token.endsWith("/>")) stack.push(token);
    }
    return null;
  };
  const typeText = async (text) => {
    for (const character of text) {
      run("shell", "input", "text", character === " " ? "%s" : character);
      await pause(60);
    }
  };
  const tap = async (predicate, description) => {
    let previousBounds;
    let node;
    let bounds;
    for (let attempt = 0; attempt < 30; attempt += 1) {
      node = clickableTarget(predicate);
      bounds = node?.match(/bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/);
      if (bounds && bounds[0] === previousBounds) break;
      previousBounds = bounds?.[0];
      await pause(250);
    }
    assert(node && bounds, `Could not find an enabled, clickable native ${description} with usable bounds.`);
    const x = (Number(bounds[1]) + Number(bounds[3])) / 2;
    const y = (Number(bounds[2]) + Number(bounds[4])) / 2;
    run("shell", "input", "tap", String(x), String(y));
    await pause(350);
    return { x, y, description, enabledAndClickable: true };
  };
  const hasText = (text) => nodes().some((node) => /text="[^"]*"/.test(node) && node.includes(`text="${xmlAttribute(text)}"`));
  const waitFor = async (predicate, description, attempts = 45) => {
    for (let attempt = 0; attempt < attempts; attempt += 1) {
      if (predicate()) return;
      await pause(500);
    }
    throw new Error(`Native UI did not reach ${description} within ${attempts / 2} seconds.`);
  };
  return { serial, adb, run, pause, nodes, tap, hasText, waitFor, typeText, controlState };
}

async function fillNativeText(context, predicate, description, text, isCorrect = (value) => value === text) {
  let observedLength = -1;
  for (let attempt = 1; attempt <= 3; attempt += 1) {
    await context.tap(predicate, description);
    await context.waitFor(() => context.nodes().some((node) => predicate(node) && /focused="true"/.test(node)), `focused ${description}`);
    await context.pause(800);
    context.run("shell", "input", "keyevent", "KEYCODE_MOVE_END");
    for (const key of Array(128).fill("KEYCODE_DEL")) context.run("shell", "input", "keyevent", key);
    await context.waitFor(() => {
      const node = context.nodes().find(predicate) ?? "";
      return (node.match(/\btext="([^"]*)"/)?.[1] ?? "").length === 0;
    }, `cleared ${description}`);
    await context.typeText(text);
    await context.pause(500);
    const node = context.nodes().find(predicate) ?? "";
    const value = node.match(/\btext="([^"]*)"/)?.[1] ?? "";
    observedLength = value.length;
    if (isCorrect(value)) return;
  }
  throw new Error(`Native text entry did not settle for ${description}: expected ${text.length} characters, received ${observedLength}; no field content logged.`);
}

async function nativeMfaType() {
  const state = await readState();
  assert(typeof state.totpSecret === "string", "No enrolled TOTP secret is available in private state.");
  const context = nativeContext();
  const { serial, run, tap, hasText, waitFor, pause } = context;
  await waitFor(() => hasText("Authenticator code"), "native MFA entry");
  const invalid = args.includes("--invalid");
  const code = invalid ? invalidTotpCode(state.totpSecret) : generateTotpCode(state.totpSecret);
  await fillNativeText(context, (node) => /class="android\.widget\.EditText"/.test(node), "MFA code field", code, (value) => value === code);
  run("shell", "input", "keyevent", "KEYCODE_BACK");
  await pause(400);
  await tap((node) => node.includes('text="Verify and continue"'), "MFA submit button");
  console.log(JSON.stringify({ typed: true, invalid, submitted: true, device: serial, codeRecorded: false }));
}

async function nativeSignIn() {
  const state = await readState();
  const context = nativeContext();
  const { serial, run, pause, tap, nodes, waitFor } = context;
  await waitFor(() => nodes().some((node) => /class="android\.widget\.EditText"/.test(node) && /password="false"/.test(node)), "native sign-in screen");
  const isEmailField = (node) => /class="android\.widget\.EditText"/.test(node) && /password="false"/.test(node);
  const isPasswordField = (node) => /password="true"/.test(node) && /class="android\.widget\.EditText"/.test(node);
  await fillNativeText(context, isEmailField, "email field", state.email);
  run("shell", "input", "keyevent", "KEYCODE_BACK");
  await pause(900);
  await fillNativeText(context, isPasswordField, "password field", state.password, (value) => value.length === state.password.length);
  run("shell", "input", "keyevent", "KEYCODE_BACK");
  await pause(1400);
  await tap((node) => node.includes('text="Sign in"'), "sign-in button");
  console.log(JSON.stringify({ submitted: true, emailVerified: true, device: serial, credentialsRecorded: false, coordinatesDiscovered: true }));
}

async function nativeSessionCheck() {
  const state = await readState();
  const { run, hasText, waitFor, nodes } = nativeContext();
  const coldRestart = args.includes("--restart");
  if (coldRestart) {
    run("shell", "am", "force-stop", "com.duewise.app");
    run("shell", "am", "start", "-W", "-n", "com.duewise.app/.MainActivity");
  }
  const offlineStatus = args.includes("--offline-status");
  if (offlineStatus) {
    const localBackendReachable = await fetch("http://127.0.0.1:3001/login", { signal: AbortSignal.timeout(3000) }).then(() => true).catch(() => false);
    assert(!localBackendReachable, "Refusing an invalid negative test: stop the local development backend first, and clear only disposable app data on the designated test AVD.");
    await waitFor(() => hasText("We couldn't verify your security status") && hasText("Try security check again") && hasText("Your workspace stays locked until this check succeeds. Check your connection and try again; you do not need to enter a code yet."), "durable fail-closed MFA-status recovery screen");
    assert(!hasText("Authenticator code"), "An unreachable MFA-status check must not request an unverifiable OTP.");
    const errorPattern = /text="[^"]*(?:Could not|couldn't|cannot|Failed|Unable|try again|connection)[^"]*"/i;
    await waitFor(() => errorPattern.test(nodes().join("\n")), "visible authentication error while MFA status is unreachable");
  } else {
    await waitFor(() => /text="(GOOD MORNING|GOOD AFTERNOON|GOOD EVENING)"/i.test(nodes().join("\n")), "authenticated dashboard");
    await waitFor(() => !hasText("Authenticator code") && !hasText("Sign in to Duewise"), "trusted session dismissal of password and MFA prompts");
  }
  const signedIn = !offlineStatus && hasText("Tasks");
  const dashboardVisible = /text="(GOOD MORNING|GOOD AFTERNOON|GOOD EVENING)"/i.test(nodes().join("\n"));
  if (offlineStatus) assert(!dashboardVisible, "The application rendered the dashboard while MFA status was unreachable.");
  else assert(signedIn, "Firebase session and trusted-device cookie did not preserve signed-in state; MFA still required or password sign-in shown.");
  const errorFeedback = offlineStatus ? nodes().find((node) => /text="[^"]*(?:Could not|couldn't|cannot|Failed|Unable|try again|connection)[^"]*"/i.test(node))?.match(/\btext="([^"]*)"/)?.[1] ?? null : null;
  const report = { uid: state.uid, coldRestart, offlineStatus, signedIn, passwordPromptShown: hasText("Sign in to Duewise"), mfaPromptShown: hasText("Authenticator code"), dashboardVisible, errorFeedbackVisible: Boolean(errorFeedback), errorFeedback, credentialsRecorded: false, rawNetworkDetailsRecorded: false, checkedAt: new Date().toISOString() };
  const path = await saveJson(offlineStatus ? "native-mfa-status-failure.json" : coldRestart ? "native-cold-restart.json" : "native-signed-in.json", report);
  console.log(JSON.stringify({ ...report, report: path }, null, 2));
}

async function productionViewerCheck() {
  assert(!isLocal, "production-viewer-check requires the production BFF URL.");
  const state = await readState();
  const fixtureReport = JSON.parse(await readFile(resolve(evidenceDir, "native-viewer-fixtures.json"), "utf8"));
  assert(fixtureReport.uid === state.uid && Array.isArray(fixtureReport.fixtures), "The viewer fixtures do not belong to this disposable account.");
  const token = await firebaseToken(state);
  await prepareMfaSession(token, state);
  const stream = (await api(token, "GET", "/api/stream", 200)).data;
  const checks = [];
  for (const fixture of fixtureReport.fixtures) {
    const item = stream.find((candidate) => candidate.id === fixture.id);
    assert(item?.storagePath === fixture.storagePath, `Production did not retain the ${fixture.contentType} fixture reference.`);
    const signed = (await api(token, "POST", "/api/storage/read-url", 200, { storagePath: fixture.storagePath })).data;
    const target = new URL(signed.url);
    const response = await fetch(target);
    const bytes = Buffer.from(await response.arrayBuffer());
    const errorCode = response.ok ? null : (bytes.toString("utf8").match(/<Code>([^<]+)<\/Code>/)?.[1] ?? null);
    const check = {
      fixtureId: fixture.id,
      storagePath: fixture.storagePath,
      fixtureBucket: fixture.bucket,
      signedBucket: target.hostname === "storage.googleapis.com" ? target.pathname.split("/").filter(Boolean)[0] ?? null : null,
      expectedPathPresent: target.pathname.endsWith(fixture.storagePath),
      https: target.protocol === "https:",
      status: response.status,
      errorCode,
      bytes: response.ok ? bytes.byteLength : null,
      exactBytes: response.ok && sha256(bytes) === fixture.sha256,
      signedUrlRecorded: false,
    };
    checks.push(check);
    console.log(JSON.stringify(check));
  }
  const report = { baseUrl, uid: state.uid, checks, allExact: checks.every((check) => check.status === 200 && check.exactBytes), signedUrlsRecorded: false, checkedAt: new Date().toISOString() };
  const path = await saveJson("production-viewer-storage.json", report);
  console.log(JSON.stringify({ allExact: report.allExact, report: path }));
  assert(report.allExact, "Production storage did not return the exact fixture bytes; see the redacted storage report.");
}

async function invalidateUser() {
  const state = await readState();
  let deletion = "deleted";
  try { await getAuth(adminApp()).deleteUser(state.uid); }
  catch (error) {
    if (error?.errorInfo?.code !== "auth/user-not-found" && error?.code !== "auth/user-not-found") throw error;
    deletion = "already-deleted";
  }
  let authGone = false;
  try { await getAuth(adminApp()).getUser(state.uid); }
  catch (error) { authGone = error?.errorInfo?.code === "auth/user-not-found" || error?.code === "auth/user-not-found"; }
  assert(authGone, "Deleted Firebase Auth user still exists.");
  await saveState({ ...state, invalidatedAt: new Date().toISOString() });
  const path = await saveJson("99-auth-invalidation.json", { uid: state.uid, deletion, authGone, invalidatedAt: new Date().toISOString() });
  console.log(JSON.stringify({ deletion, authGone, uid: state.uid, report: path }));
}

function summarizeBody(body) {
  if (Array.isArray(body?.data)) return { envelope: "data[]", count: body.data.length };
  if (body?.data && typeof body.data === "object") {
    const summary = { envelope: "data{}", keys: Object.keys(body.data).sort() };
    if (typeof body.data.id === "string") summary.id = body.data.id;
    return summary;
  }
  if (body?.ok === true) return { envelope: "ok", ok: true };
  return { envelope: "error", error: body?.error, code: body?.code, details: body?.details ? Object.keys(body.details) : undefined };
}

async function api(token, method, path, expected, body) {
  const response = await fetch(`${baseUrl}${path}`, {
    method,
    headers: {
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(token && mfaCookies ? { Cookie: mfaCookies } : {}),
      ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
    },
    ...(body !== undefined ? { body: JSON.stringify(body) } : {}),
  });
  const text = await response.text();
  let json;
  try { json = JSON.parse(text); } catch { throw new Error(`${method} ${path}: non-JSON ${response.status}`); }
  const allowed = Array.isArray(expected) ? expected : [expected];
  const record = { method, path, status: response.status, ...summarizeBody(json) };
  results.push(record);
  if (!allowed.includes(response.status)) {
    console.error(JSON.stringify(record));
    throw new Error(`${method} ${path}: expected ${allowed.join("/")}, got ${response.status}: ${json?.error ?? "unknown error"}`);
  }
  if (allowed.some((status) => status >= 200 && status < 300)) {
    if (path.includes("/delete") || method === "DELETE") {
      if (json?.ok !== true) throw new Error(`${method} ${path}: missing {ok:true}`);
    } else if (!json || typeof json !== "object" || !("data" in json)) {
      throw new Error(`${method} ${path}: missing data envelope`);
    }
  } else if (!json?.error) {
    throw new Error(`${method} ${path}: expected an error envelope`);
  }
  console.log(JSON.stringify(record));
  return json;
}

function assert(condition, message) {
  if (!condition) throw new Error(message);
}

function timestampKind(value) {
  return typeof value === "string" && /^\d{4}-\d{2}-\d{2}T/.test(value) ? "ISO" : typeof value;
}

function checkTimestamp(label, item) {
  const createdKind = timestampKind(item.createdAt);
  const updatedKind = timestampKind(item.updatedAt);
  results.push({ check: "timestamps", label, createdAt: createdKind, updatedAt: updatedKind });
  if (isLocal || args.includes("--strict")) {
    assert(createdKind === "ISO" && updatedKind === "ISO", `${label}: timestamps were not serialized to ISO strings`);
  } else if (createdKind !== "ISO" || updatedKind !== "ISO") {
    differences.push(`${label}: production returned ${createdKind}/${updatedKind} timestamp representations instead of the repaired local ISO representation.`);
  }
}

function observeCleared(label, item, fields) {
  for (const field of fields) {
    const cleared = field === "purchasePrice" ? item[field] === null || item[field] === "" : item[field] === "";
    results.push({ check: "clear", label, field, valueType: item[field] === null ? "null" : typeof item[field], cleared });
    if (isLocal || args.includes("--strict")) assert(cleared, `${label}: ${field} did not clear; got ${JSON.stringify(item[field])}`);
    else if (!cleared) differences.push(`${label}: production PATCH did not clear ${field}; repaired local BFF behavior awaits Hosting deployment.`);
  }
}

function sha256(bytes) { return createHash("sha256").update(bytes).digest("hex"); }

function nativeTestPng() {
  // A genuine 160x100 RGB image: color blocks and a diagonal, not a fake extension payload.
  const width = 160;
  const height = 100;
  const pixels = Buffer.alloc(height * (width * 3 + 1));
  for (let y = 0; y < height; y += 1) {
    const row = y * (width * 3 + 1);
    pixels[row] = 0;
    for (let x = 0; x < width; x += 1) {
      const offset = row + 1 + x * 3;
      pixels[offset] = x < width / 2 ? 234 : 44;
      pixels[offset + 1] = y < height / 2 ? 116 : 153;
      pixels[offset + 2] = y - 20 < x && x < y + 20 ? 40 : 225;
    }
  }
  function crc32(bytes) {
    let crc = 0xffffffff;
    for (const byte of bytes) {
      crc ^= byte;
      for (let bit = 0; bit < 8; bit += 1) crc = (crc & 1) ? 0xedb88320 ^ (crc >>> 1) : crc >>> 1;
    }
    return (crc ^ 0xffffffff) >>> 0;
  }
  function chunk(type, body) {
    const length = Buffer.alloc(4);
    length.writeUInt32BE(body.length);
    const crc = Buffer.alloc(4);
    const header = Buffer.from(type, "ascii");
    crc.writeUInt32BE(crc32(Buffer.concat([header, body])));
    return Buffer.concat([length, header, body, crc]);
  }
  const dimensions = Buffer.alloc(13);
  dimensions.writeUInt32BE(width, 0);
  dimensions.writeUInt32BE(height, 4);
  dimensions[8] = 8;
  dimensions[9] = 2;
  return Buffer.concat([
    Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
    chunk("IHDR", dimensions),
    chunk("IDAT", deflateSync(pixels)),
    chunk("IEND", Buffer.alloc(0)),
  ]);
}

const png = nativeTestPng();

async function uploadAndVerify(token, state, kind, asset = { bytes: png, contentType: "image/png", extension: "png" }) {
  const fileName = `${state.marker}-${kind}.${asset.extension}`;
  const signed = (await api(token, "POST", `/api/${kind}/upload-url`, 200, { fileName, contentType: asset.contentType })).data;
  assert(signed.storagePath.startsWith(`users/${state.uid}/${kind}/`), `${kind}: upload path is not scoped to disposable UID`);
  assert(signed.fileUrl === `gs://${signed.bucket}/${signed.storagePath}`, `${kind}: fileUrl does not match storagePath`);
  uploads.set(signed.storagePath, signed.bucket);
  let previousBuckets = {};
  try { previousBuckets = JSON.parse(await readFile(resolve(evidenceDir, "upload-buckets.json"), "utf8")); } catch {}
  await saveJson("upload-buckets.json", { ...previousBuckets, ...Object.fromEntries(uploads) });
  results.push({ check: "signed-upload-url", kind, bucket: signed.bucket, storagePath: signed.storagePath, ttl: "server-configured" });
  const put = await fetch(signed.uploadUrl, { method: "PUT", headers: { "Content-Type": asset.contentType }, body: asset.bytes });
  results.push({ method: "PUT", path: `signed-${kind}-upload`, status: put.status, byteCount: asset.bytes.length });
  if (put.status !== 200) {
    const xml = await put.text();
    const code = xml.match(/<Code>([^<]+)<\/Code>/)?.[1];
    const message = xml.match(/<Message>([^<]+)<\/Message>/)?.[1];
    throw new Error(`${kind}: signed GCS PUT failed (${put.status})${code ? ` ${code}` : ""}${message ? `: ${message}` : ""}`);
  }
  const [stored] = await getStorage(adminApp()).bucket(signed.bucket).file(signed.storagePath).download();
  assert(sha256(stored) === sha256(asset.bytes), `${kind}: Admin GCS byte read-back differs`);
  results.push({ check: "gcs-readback", kind, storagePath: signed.storagePath, bytes: stored.length, sha256: sha256(stored) });
  return { ...signed, fileName, contentType: asset.contentType };
}

async function verifySignedRead(token, upload, download = false, expectedBytes = png) {
  const route = download ? "/api/storage/download-url" : "/api/storage/read-url";
  const signed = (await api(token, "POST", route, 200, { storagePath: upload.storagePath })).data;
  assert(typeof signed.url === "string" && signed.url.startsWith("https://"), "Signed read URL is absent or not HTTPS");
  const response = await fetch(signed.url);
  const bytes = Buffer.from(await response.arrayBuffer());
  results.push({ method: "GET", path: download ? "signed-download" : "signed-read", status: response.status, disposition: response.headers.get("content-disposition") ? "present" : "absent", bytes: bytes.length });
  assert(response.status === 200 && sha256(bytes) === sha256(expectedBytes), "Signed URL did not return the uploaded bytes");
  assert(!download || /attachment/i.test(response.headers.get("content-disposition") ?? ""), "Download URL did not request attachment disposition");
}

function nativeTestPdf(pageCount = 1) {
  assert(Number.isInteger(pageCount) && pageCount > 0 && pageCount <= 10, "Test PDF must have 1–10 pages.");
  const objects = [
    "<< /Type /Catalog /Pages 2 0 R >>",
    `<< /Type /Pages /Kids [${Array.from({ length: pageCount }, (_, index) => `${4 + index * 2} 0 R`).join(" ")}] /Count ${pageCount} >>`,
    "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
  ];
  for (let index = 0; index < pageCount; index += 1) {
    const content = `BT\n/F1 28 Tf\n72 680 Td\n(Duewise native PDF viewer smoke test - Page ${index + 1} of ${pageCount})\nTj\nET\n`;
    objects.push(`<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 3 0 R >> >> /Contents ${5 + index * 2} 0 R >>`);
    objects.push(`<< /Length ${Buffer.byteLength(content)} >>\nstream\n${content}endstream`);
  }
  let pdf = "%PDF-1.4\n";
  const offsets = [];
  objects.forEach((object, index) => {
    offsets.push(Buffer.byteLength(pdf));
    pdf += `${index + 1} 0 obj\n${object}\nendobj\n`;
  });
  const xrefOffset = Buffer.byteLength(pdf);
  pdf += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`;
  pdf += offsets.map((offset) => `${String(offset).padStart(10, "0")} 00000 n \n`).join("");
  pdf += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xrefOffset}\n%%EOF\n`;
  return Buffer.from(pdf, "ascii");
}

async function prepareViewerFixtures() {
  const state = await readState();
  const token = await firebaseToken(state);
  await prepareMfaSession(token, state);
  let ready = false;
  try {
    // Idempotently remove only this harness's previous viewer records and GCS objects.
    const previous = (await api(token, "GET", "/api/stream", 200)).data;
    for (const item of previous.filter((item) => typeof item.message === "string" && new RegExp(`^${state.marker} native (image|pdf) viewer$`).test(item.message))) {
      await api(token, "DELETE", `/api/stream?id=${encodeURIComponent(item.id)}`, 200);
    }
    const assets = [
      { kind: "image", bytes: png, contentType: "image/png", extension: "png" },
      { kind: "pdf", bytes: nativeTestPdf(3), contentType: "application/pdf", extension: "pdf" },
    ];
    const fixtures = [];
    for (const asset of assets) {
      const upload = await uploadAndVerify(token, state, "stream", asset);
      await verifySignedRead(token, upload, false, asset.bytes);
      const item = (await api(token, "POST", "/api/stream", 201, { message: `${state.marker} native ${asset.kind} viewer`, storagePath: upload.storagePath, fileName: upload.fileName, contentType: upload.contentType })).data;
      created.streamItems.push(item.id);
      fixtures.push({ id: item.id, fileName: upload.fileName, contentType: asset.contentType, byteSize: asset.bytes.length, sha256: sha256(asset.bytes), bucket: upload.bucket, storagePath: upload.storagePath });
    }
    const report = { uid: state.uid, fixtures, liveStorageVerified: true, readyToRemove: true, completedAt: new Date().toISOString() };
    const path = await saveJson("native-viewer-fixtures.json", report);
    ready = true;
    console.log(JSON.stringify({ prepared: true, fixtures, report: path, signedUrlsRecorded: false }, null, 2));
  } finally {
    if (!ready) await cleanupApiRecords(token);
  }
}

async function nativeInspect() {
  const { nodes, serial } = nativeContext();
  const state = await readState();
  const emailNode = nodes().find((node) => /class="android\.widget\.EditText"/.test(node) && /password="false"/.test(node)) ?? "";
  const currentEmail = emailNode.match(/\btext="([^"]*)"/)?.[1] ?? "";
  const emailEntry = {
    fieldPresent: Boolean(emailNode),
    focused: emailNode.includes('focused="true"'),
    characterCount: currentEmail.length,
    expectedCharacterCount: state.email.length,
    matchesExpected: currentEmail === state.email,
    isEmpty: currentEmail.length === 0,
    credentialsRecorded: false,
  };
  const controls = nodes().map((node) => {
    const attribute = (name) => node.match(new RegExp(`\\b${name}="([^"]*)"`))?.[1] ?? "";
    return {
      kind: attribute("class").split(".").pop(),
      text: attribute("password") === "true" || attribute("class").includes("EditText") ? "<redacted>" : attribute("text"),
      description: attribute("content-desc"),
      clickable: attribute("clickable"),
      focused: attribute("focused"),
      bounds: attribute("bounds"),
    };
  }).filter((control) => control.text || control.description || control.focused === "true");
  const path = await saveJson("native-ui-inspection.json", { device: serial, emailEntry, controls, passwordOrCodeRecorded: false, capturedAt: new Date().toISOString() });
  console.log(JSON.stringify({ device: serial, emailEntry, controls, report: path }, null, 2));
}

async function nativeViewerFixture(kind) {
  const state = await readState();
  const report = JSON.parse(await readFile(resolve(evidenceDir, "native-viewer-fixtures.json"), "utf8"));
  const fixture = report.fixtures?.find((item) => report.uid === state.uid && item.contentType === (kind === "pdf" ? "application/pdf" : "image/png"));
  assert(fixture?.storagePath?.startsWith(`users/${state.uid}/stream/`) && fixture.bucket, `Missing --prepare viewer ${kind} fixture.`);
  assert(fixture.fileName.startsWith(state.marker), "Viewer fixture does not belong to the disposable account.");
  return { state, fixture };
}

async function nativeViewerCheck() {
  const kind = args.includes("--pdf") ? "pdf" : "image";
  const { fixture } = await nativeViewerFixture(kind);
  const { nodes, tap, waitFor, hasText, run, pause, controlState } = nativeContext();
  await waitFor(() => hasText("YOUR PRIVATE DROP ZONE"), "native Stream fixture view before viewer test");
  const open = async () => {
    if (kind === "pdf") {
      await waitFor(() => hasText(fixture.fileName), "PDF attachment row");
      await tap((node) => node.includes('text="Open"'), "PDF attachment Open button");
    } else {
      await tap((node) => node.includes(`content-desc="${fixture.fileName}"`) || node.includes(`text="${fixture.fileName}"`), "image preview control");
    }
  };
  await open();
  const description = kind === "pdf" ? `${fixture.fileName}, page 1 of 3` : fixture.fileName;
  await waitFor(() => nodes().some((node) => node.includes(`content-desc="${description}"`)), `decoded ${kind} bitmap`);
  await waitFor(() => hasText("100%"), `${kind} fitted zoom`);
  assert(!hasText("Couldn't open this file") && !hasText("Couldn't render this page"), "Native viewer showed decoded content and a failure simultaneously.");
  // A real double tap must use the app's gesture handler; no ViewModel or raw screenshot substitute.
  run("shell", "input", "tap", "540", "1100");
  await pause(80);
  run("shell", "input", "tap", "540", "1100");
  await waitFor(() => hasText("200%"), `${kind} double-tap zoom to 200%`);
  run("shell", "input", "swipe", "540", "1100", "620", "1160", "240");
  run("shell", "input", "tap", "540", "1100");
  await pause(80);
  run("shell", "input", "tap", "540", "1100");
  await waitFor(() => hasText("100%"), `${kind} double-tap reset to 100%`);
  const pages = [];
  const disabledBounds = [];
  if (kind === "pdf") {
    pages.push(1);
    await tap((node) => node.includes('text="Next"'), "next PDF page");
    await waitFor(() => nodes().some((node) => node.includes(`content-desc="${fixture.fileName}, page 2 of 3"`)), "decoded second PDF page");
    pages.push(2);
    await tap((node) => node.includes('text="Next"'), "third PDF page");
    await waitFor(() => nodes().some((node) => node.includes(`content-desc="${fixture.fileName}, page 3 of 3"`)), "decoded third PDF page");
    pages.push(3);
    await waitFor(() => controlState((node) => node.includes('text="Next"'))?.enabled === false, "disabled PDF next control at the final page");
    disabledBounds.push("last-next-disabled");
    await tap((node) => node.includes('text="Previous"'), "previous PDF page");
    await waitFor(() => nodes().some((node) => node.includes(`content-desc="${fixture.fileName}, page 2 of 3"`)), "decoded previous PDF page");
    pages.push(2);
    await tap((node) => node.includes('text="Previous"'), "first PDF page");
    await waitFor(() => nodes().some((node) => node.includes(`content-desc="${fixture.fileName}, page 1 of 3"`)), "decoded first PDF page after reverse navigation");
    pages.push(1);
    await waitFor(() => controlState((node) => node.includes('text="Previous"'))?.enabled === false, "disabled PDF previous control at the first page");
    disabledBounds.push("first-previous-disabled");
  }
  await tap((node) => node.includes('content-desc="Close file viewer"'), "close file viewer");
  await waitFor(() => hasText("YOUR PRIVATE DROP ZONE"), "Stream after closing the viewer");
  await open();
  await waitFor(() => nodes().some((node) => node.includes(`content-desc="${description}"`)), `${kind} rendering after close and reopen`);
  await waitFor(() => hasText("100%"), `${kind} zoom restoration to 100% after reopen`);
  await tap((node) => node.includes('content-desc="Close file viewer"'), "close file viewer after reopen");
  const report = { kind, fileName: fixture.fileName, byteCount: fixture.byteSize, sha256: fixture.sha256, decoded: true, zoomPercent: [100, 200, 100], dragPerformed: true, pages, disabledBounds, closedAndReopened: true, signedUrlOrContentRecorded: false, checkedAt: new Date().toISOString() };
  const path = await saveJson(`native-${kind}-viewer.json`, report);
  console.log(JSON.stringify({ ...report, report: path }, null, 2));
}

async function nativeInvalidFileCheck() {
  const { state, fixture } = await nativeViewerFixture("image");
  const corrupt = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAFElEQVR4nGP8z8DAwMDAxMDAwMAAAAwAAf8B9pQAAAAASUVORK5CYII=", "base64");
  const object = getStorage(adminApp()).bucket(fixture.bucket).file(fixture.storagePath);
  const [original] = await object.download();
  assert(sha256(original) === fixture.sha256, "Original native image no longer matches the verified upload; refusing invalid-file test.");
  const { nodes, tap, waitFor, hasText } = nativeContext();
  let errorShown = false;
  let retryFailed = false;
  let repaired = false;
  try {
    await object.save(corrupt, { metadata: { contentType: "image/png" } });
    await waitFor(() => hasText("YOUR PRIVATE DROP ZONE"), "Stream before damaged-file test");
    await tap((node) => node.includes(`content-desc="${fixture.fileName}"`) || node.includes(`text="${fixture.fileName}"`), "damaged image fixture control");
    await waitFor(() => hasText("Couldn't open this file"), "visible damaged-file failure");
    assert(nodes().some((node) => /incomplete, damaged, or unsupported|could not be decoded completely/.test(node)), "Damaged image did not produce an actionable decode error.");
    errorShown = true;
    await tap((node) => node.includes('text="Try again"'), "damaged-file retry while still corrupt");
    await waitFor(() => hasText("Couldn't open this file"), "damaged-file retry failure");
    retryFailed = true;
    await object.save(original, { metadata: { contentType: "image/png", cacheControl: "private, max-age=0, no-cache" } });
    repaired = true;
    await tap((node) => node.includes('text="Try again"'), "damaged-file retry after restoring valid bytes");
    await waitFor(() => nodes().some((node) => node.includes(`content-desc="${fixture.fileName}"`)), "decoded repaired image after retry");
    await waitFor(() => hasText("100%"), "repaired image ready");
    await tap((node) => node.includes('content-desc="Close file viewer"'), "close repaired image");
  } finally {
    if (!repaired) await object.save(original, { metadata: { contentType: "image/png", cacheControl: "private, max-age=0, no-cache" } });
  }
  const [restored] = await object.download();
  assert(sha256(restored) === fixture.sha256, "Damaged native image fixture was not restored.");
  const report = { uid: state.uid, fileName: fixture.fileName, errorShown, retryFailed, repairedAndRendered: true, restoredSha256: sha256(restored), signedUrlOrContentRecorded: false, checkedAt: new Date().toISOString() };
  const path = await saveJson("native-damaged-file-recovery.json", report);
  console.log(JSON.stringify({ ...report, report: path }, null, 2));
}

function externalActivity(run) {
  const output = run("shell", "dumpsys", "activity", "activities");
  const line = output.split("\n").findLast((item) => item.includes("topResumedActivity=")) ?? output.split("\n").findLast((item) => item.includes("mResumedActivity"));
  const match = line?.match(/\b([a-zA-Z][\w]*(?:\.[\w]+)+)\/([.\w$]+)/);
  return match ? { packageName: match[1], activityName: match[2] } : null;
}

async function nativeExternalFileCheck() {
  const kind = args.includes("--pdf") ? "pdf" : "image";
  const { fixture } = await nativeViewerFixture(kind);
  const { nodes, run, tap, pause, waitFor, hasText } = nativeContext();
  await waitFor(() => hasText("YOUR PRIVATE DROP ZONE"), "Stream before external file test");
  if (kind === "pdf") {
    await waitFor(() => hasText(fixture.fileName), "PDF attachment before external file test");
    await tap((node) => node.includes('text="Open"'), "PDF attachment Open button");
  } else {
    await tap((node) => node.includes(`content-desc="${fixture.fileName}"`) || node.includes(`text="${fixture.fileName}"`), "image attachment preview");
  }
  const description = kind === "pdf" ? `${fixture.fileName}, page 1 of 3` : fixture.fileName;
  await waitFor(() => nodes().some((node) => node.includes(`content-desc="${description}"`)), `decoded ${kind} before external handoff`);
  const handoff = await tap((node) => node.includes('content-desc="Open in another app"'), "private external handoff");
  await pause(600);
  let receivedBy;
  let unavailableMessage = false;
  await waitFor(() => {
    receivedBy = externalActivity(run);
    unavailableMessage = hasText("No installed app can open this file type.");
    return (receivedBy && receivedBy.packageName !== "com.duewise.app") || unavailableMessage;
  }, "external viewer activity or explicit unavailable-handler feedback");
  const handlerLaunched = Boolean(receivedBy && receivedBy.packageName !== "com.duewise.app");
  run("shell", "input", "keyevent", "KEYCODE_BACK");
  await pause(500);
  await waitFor(() => hasText("FILE PREVIEW") || hasText("YOUR PRIVATE DROP ZONE"), "return from external file activity");
  if (nodes().some((node) => node.includes('content-desc="Close file viewer"'))) {
    await tap((node) => node.includes('content-desc="Close file viewer"'), "close viewer after external handoff");
  }
  const report = {
    kind,
    decodedBeforeHandoff: true,
    privateCopyRequested: true,
    handoffCoordinates: { x: handoff.x, y: handoff.y },
    handlerLaunched,
    receivingActivity: handlerLaunched ? receivedBy : null,
    unavailableHandlerFeedbackVisible: unavailableMessage,
    returnedToDuewise: true,
    uriOrDownloadedContentRecorded: false,
    checkedAt: new Date().toISOString(),
  };
  const path = await saveJson(`native-external-${kind}.json`, report);
  console.log(JSON.stringify({ ...report, report: path }, null, 2));
}

async function nativeTap() {
  const index = args.indexOf("--text");
  const text = index >= 0 ? args[index + 1] : undefined;
  assert(typeof text === "string" && text && !text.includes('"'), "Use --text with a visible native control label.");
  const { tap, serial } = nativeContext();
  const escapedText = xmlAttribute(text);
  const hit = await tap((node) => node.includes(`text="${escapedText}"`) || node.includes(`content-desc="${escapedText}"`), "requested control");
  console.log(JSON.stringify({ action: "tap", target: text, device: serial, hit }));
}

async function nativeAssertText() {
  const index = args.indexOf("--text");
  const text = index >= 0 ? args[index + 1] : undefined;
  assert(typeof text === "string" && text && !text.includes('"'), "Use --text with an expected native label.");
  const { hasText, waitFor, nodes, serial } = nativeContext();
  await waitFor(() => hasText(text), `native text ${text}`);
  console.log(JSON.stringify({ assert: "text-visible", text, device: serial, bounds: nodes().filter((node) => node.includes(`text="${xmlAttribute(text)}"`)).map((node) => node.match(/bounds="[^"]+"/)?.[0]) }));
}

async function nativeWrongCodeCheck() {
  const state = await readState();
  assert(state.totpSecret, "Wrong-code testing requires an enrolled disposable account.");
  const { hasText, waitFor } = nativeContext();
  args.push("--invalid");
  try { await nativeMfaType(); } finally { args.pop(); }
  await waitFor(() => hasText("That code didn't match. Check your authenticator app and try again."), "explicit wrong-code feedback");
  assert(!hasText("Tasks"), "A wrong one-time code reached the authenticated workspace before correction.");
  await nativeMfaType();
  await waitFor(() => hasText("Tasks") && !hasText("Authenticator code"), "successful genuine OTP retry");
  const report = { uid: state.uid, wrongCodeRejected: true, workspaceOpenedBeforeCorrection: false, validRetryAccepted: true, credentialsOrCodeRecorded: false, completedAt: new Date().toISOString() };
  const path = await saveJson("native-wrong-code.json", report);
  console.log(JSON.stringify({ ...report, report: path }, null, 2));
}

async function cleanupApiRecords(token) {
  const routeFor = { lifeEvents: "life-events", familyMembers: "family" };
  for (const [collection, ids] of Object.entries(created)) {
    const route = routeFor[collection] ?? collection;
    for (const id of [...new Set(ids)].reverse()) {
      try { await api(token, "DELETE", `/api/${route}?id=${encodeURIComponent(id)}`, 200); }
      catch (error) { differences.push(`API cleanup ${route}/${id}: ${error.message}`); }
    }
  }
  for (const [path, bucket] of uploads) {
    try { await getStorage(adminApp()).bucket(bucket).file(path).delete({ ignoreNotFound: true }); }
    catch (error) { differences.push(`GCS cleanup ${path}: ${error.message}`); }
  }
}

async function prepareMfaSession(token, state) {
  if (!state.mfaEnrolledAt) return false;
  assert(typeof state.totpSecret === "string", "The enrolled disposable account is missing its private TOTP state.");
  const response = await fetch(`${baseUrl}/api/mfa/verify`, {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify({ code: generateTotpCode(state.totpSecret), rememberDevice: true }),
  });
  const body = await response.json();
  const record = { method: "POST", path: "/api/mfa/verify (disposable harness)", status: response.status, ...summarizeBody(body) };
  results.push(record);
  console.log(JSON.stringify(record));
  assert(response.status === 200 && body?.data?.verified === true, "The disposable harness could not establish a genuine MFA session.");
  mfaCookies = (response.headers.getSetCookie?.() ?? []).filter((cookie) => cookie.startsWith("duewise_mfa_trusted=")).map((cookie) => cookie.split(";", 1)[0]).join("; ");
  assert(mfaCookies, "The disposable harness did not receive a trusted-device cookie.");
  return true;
}

async function smoke() {
  const state = await readState();
  const token = await firebaseToken(state);
  const enrolled = await prepareMfaSession(token, state);
  const db = getFirestore(adminApp());
  await mkdir(evidenceDir, { recursive: true, mode: 0o700 });
  try {
    await api(null, "GET", "/api/tasks", 401);
    await api("invalid-smoke-token", "GET", "/api/tasks", 401);
    const mfa = (await api(token, "GET", "/api/mfa/status", 200)).data;
    assert(mfa.enabled === enrolled && mfa.verified === true, "Disposable account MFA state does not match its genuine enrollment/session state.");
    results.push({ check: "mfa", enabled: enrolled, verified: true, genuineSessionEstablished: true });
    await api(token, "POST", "/api/me", 200);

    const taskTitle = `${state.marker} recurring task`;
    const task = (await api(token, "POST", "/api/tasks", 201, {
      title: taskTitle, category: "Other", dueDate: "2026-12-15", reminderDates: ["2026-12-14"], status: "upcoming", recurrenceInterval: "weekly", recurrenceEndDate: "2027-01-31", notes: "clear this note",
    })).data;
    assert(task.id && task.title === taskTitle, "Task create content mismatch");
    created.tasks.push(task.id);
    checkTimestamp("task POST", task);
    const patchedTask = (await api(token, "PATCH", "/api/tasks", 200, { id: task.id, title: `${taskTitle} edited`, notes: "temporary note" })).data;
    assert(patchedTask.id === task.id && patchedTask.title.endsWith("edited"), "Task PATCH content mismatch");
    checkTimestamp("task PATCH", patchedTask);
    const clearedTask = (await api(token, "PATCH", "/api/tasks", 200, { id: task.id, notes: "", recurrenceEndDate: "" })).data;
    observeCleared("task PATCH", clearedTask, ["notes", "recurrenceEndDate"]);
    await api(token, "PATCH", "/api/tasks", 200, { id: task.id, status: "completed" });
    const tasks = (await api(token, "GET", "/api/tasks", 200)).data;
    const original = tasks.find((item) => item.id === task.id && item.status === "completed");
    const recurrence = tasks.find((item) => item.title === `${taskTitle} edited` && item.dueDate === "2026-12-22");
    assert(original?.status === "completed", "Completed task did not persist on GET");
    assert(recurrence?.status === "upcoming" && recurrence.recurrenceInterval === "weekly", "Weekly next occurrence missing or incorrect");
    assert(Array.isArray(recurrence.reminderDates) && recurrence.reminderDates.length === 0, "Recurrence copied source reminders");
    const uniqueRecurrenceId = recurrence.id !== task.id;
    if (!uniqueRecurrenceId) {
      const snapshot = await db.collection("users").doc(state.uid).collection("tasks").where("dueDate", "==", "2026-12-22").get();
      const actual = snapshot.docs.filter((doc) => doc.id !== task.id && doc.data().title === `${taskTitle} edited`).sort((a, b) => (b.data().createdAt?.toMillis?.() ?? 0) - (a.data().createdAt?.toMillis?.() ?? 0))[0];
      assert(actual, "Could not identify actual next-occurrence Firestore document for cleanup");
      created.tasks.push(actual.id);
      differences.push(`${isLocal ? "Local" : "Production"} recurrence response aliases the completed source ID ${task.id} instead of the new Firestore document ID ${actual.id}.`);
    } else {
      created.tasks.push(recurrence.id);
    }
    if (isLocal || args.includes("--strict")) assert(uniqueRecurrenceId, "Local recurrence response used the completed source ID for the next occurrence");
    results.push({ check: "task-recurrence", sourceStatus: original.status, nextDueDate: recurrence.dueDate, nextStatus: recurrence.status, remindersCleared: true, uniqueRecurrenceId });

    const document = (await api(token, "POST", "/api/documents", 201, { title: `${state.marker} document`, type: "Other", ownerName: "Native Smoke", issueDate: "2026-01-01", expiryDate: "2027-01-01", tags: ["smoke"], notes: "temporary" })).data;
    created.documents.push(document.id);
    checkTimestamp("document POST", document);
    const clearedDocument = (await api(token, "PATCH", "/api/documents", 200, { id: document.id, title: `${state.marker} document edited`, expiryDate: "", notes: "" })).data;
    assert(clearedDocument.title.endsWith("edited"), "Document title PATCH missing");
    observeCleared("document PATCH", clearedDocument, ["expiryDate", "notes"]);

    const subscription = (await api(token, "POST", "/api/subscriptions", 201, { name: `${state.marker} subscription`, category: "Software", cost: 12.5, currency: "USD", billingCycle: "monthly", nextBillingDate: "2026-12-15", recurrenceInterval: "monthly", recurrenceEndDate: "2027-03-31", cancellationUrl: "https://example.com/cancel", status: "active", notes: "temporary" })).data;
    assert(subscription.id && subscription.cost === 12.5, "Subscription create content mismatch");
    created.subscriptions.push(subscription.id);
    checkTimestamp("subscription POST", subscription);
    const patchedSubscription = (await api(token, "PATCH", "/api/subscriptions", 200, { id: subscription.id, name: `${subscription.name} edited`, cost: 14.25 })).data;
    assert(patchedSubscription.cost === 14.25 && patchedSubscription.name.endsWith("edited"), "Subscription update content mismatch");
    checkTimestamp("subscription PATCH", patchedSubscription);
    const clearedSubscription = (await api(token, "PATCH", "/api/subscriptions", 200, { id: subscription.id, cancellationUrl: "", recurrenceEndDate: "", notes: "" })).data;
    observeCleared("subscription PATCH", clearedSubscription, ["cancellationUrl", "recurrenceEndDate", "notes"]);
    await api(token, "PATCH", "/api/subscriptions", 200, { id: subscription.id, status: "cancelled" });
    const subscriptions = (await api(token, "GET", "/api/subscriptions", 200)).data;
    assert(subscriptions.find((item) => item.id === subscription.id)?.status === "cancelled", "Cancelled subscription missing");
    const nextSubscription = subscriptions.find((item) => item.name === `${subscription.name} edited` && item.nextBillingDate === "2027-01-15");
    assert(nextSubscription?.status === "active", "Monthly subscription recurrence missing");
    const uniqueSubscriptionRecurrenceId = nextSubscription.id !== subscription.id;
    if (!uniqueSubscriptionRecurrenceId) {
      const snapshot = await db.collection("users").doc(state.uid).collection("subscriptions").where("nextBillingDate", "==", "2027-01-15").get();
      const actual = snapshot.docs.filter((doc) => doc.id !== subscription.id && doc.data().name === `${subscription.name} edited`).sort((a, b) => (b.data().createdAt?.toMillis?.() ?? 0) - (a.data().createdAt?.toMillis?.() ?? 0))[0];
      assert(actual, "Could not identify actual next-subscription Firestore document for cleanup");
      created.subscriptions.push(actual.id);
      differences.push(`${isLocal ? "Local" : "Production"} subscription recurrence response aliases the cancelled source ID ${subscription.id} instead of the new Firestore document ID ${actual.id}.`);
    } else {
      created.subscriptions.push(nextSubscription.id);
    }
    if (isLocal || args.includes("--strict")) assert(uniqueSubscriptionRecurrenceId, "Local subscription recurrence response used the source ID for the next occurrence");
    results.push({ check: "subscription-recurrence", sourceStatus: "cancelled", nextBillingDate: nextSubscription.nextBillingDate, nextStatus: nextSubscription.status, uniqueRecurrenceId: uniqueSubscriptionRecurrenceId });

    let localStorageBlocked = false;
    try {
    const streamUpload = await uploadAndVerify(token, state, "stream");
    const stream = (await api(token, "POST", "/api/stream", 201, { message: `${state.marker} attached stream`, storagePath: streamUpload.storagePath, fileName: streamUpload.fileName, contentType: streamUpload.contentType })).data;
    created.streamItems.push(stream.id);
    assert(stream.storagePath === streamUpload.storagePath && stream.fileName === streamUpload.fileName, "Stream attachment reference mismatch");
    const streamRead = (await api(token, "GET", "/api/stream", 200)).data;
    assert(streamRead.some((item) => item.id === stream.id && item.storagePath === streamUpload.storagePath), "Stream attachment did not persist");
    await verifySignedRead(token, streamUpload);
    await verifySignedRead(token, streamUpload, true);
    await api(null, "POST", "/api/storage/read-url", 401, { storagePath: streamUpload.storagePath });
    await api(token, "POST", "/api/storage/read-url", 403, { storagePath: "users/a-different-uid/stream/secret.png" });
    await api(token, "POST", "/api/storage/download-url", 403, { storagePath: `users/${state.uid}/../outside.png` });
    results.push({ check: "storage-isolation", wrongUserPrefix: 403, parentTraversal: 403, unauthenticated: 401 });
    await api(token, "DELETE", `/api/stream?id=${encodeURIComponent(stream.id)}`, 200);
    const [deletedStreamObject] = await getStorage(adminApp()).bucket(streamUpload.bucket).file(streamUpload.storagePath).exists();
    assert(!deletedStreamObject, "Stream DELETE did not remove its GCS object");
    results.push({ check: "stream-delete", documentRemoved: true, gcsObjectRemoved: true });
    uploads.delete(streamUpload.storagePath);
    created.streamItems = created.streamItems.filter((id) => id !== stream.id);

    const inventoryUpload = await uploadAndVerify(token, state, "inventory");
    await verifySignedRead(token, inventoryUpload);
    const inventory = (await api(token, "POST", "/api/inventory", 201, { name: `${state.marker} inventory`, category: "Electronics", purchaseDate: "2026-01-01", purchasePrice: 99.95, currency: "USD", warrantyExpiryDate: "2027-01-01", documentIds: [], receiptDocumentId: "", imageUrl: inventoryUpload.fileUrl, storagePath: inventoryUpload.storagePath, notes: "temporary" })).data;
    created.inventory.push(inventory.id);
    const createImagesPersisted = inventory.imageUrl === inventoryUpload.fileUrl && inventory.storagePath === inventoryUpload.storagePath;
    if (isLocal || args.includes("--strict")) assert(createImagesPersisted, "Inventory image fields were not persisted on create");
    else if (!createImagesPersisted) differences.push("Production inventory create dropped imageUrl/storagePath; repaired local schema behavior awaits Hosting deployment.");
    const inventoryRead = (await api(token, "GET", "/api/inventory", 200)).data;
    const getImagesPersisted = inventoryRead.find((item) => item.id === inventory.id)?.storagePath === inventoryUpload.storagePath;
    if (isLocal || args.includes("--strict")) assert(getImagesPersisted, "Inventory storagePath missing on GET");
    else if (!getImagesPersisted) differences.push("Production inventory GET omitted storagePath after upload/reference create; native inventory photo display awaits Hosting deployment.");
    const patchedInventory = (await api(token, "PATCH", "/api/inventory", 200, { id: inventory.id, name: `${inventory.name} edited`, purchasePrice: 120.25 })).data;
    assert(patchedInventory.purchasePrice === 120.25, "Inventory numeric update mismatch");
    const clearedInventory = (await api(token, "PATCH", "/api/inventory", 200, { id: inventory.id, purchasePrice: null, warrantyExpiryDate: "", notes: "", storagePath: "", imageUrl: "" })).data;
    const nullablePricePersisted = clearedInventory.purchasePrice === null;
    if (isLocal || args.includes("--strict")) assert(nullablePricePersisted, "Inventory nullable price PATCH mismatch");
    else if (!nullablePricePersisted) differences.push(`Production inventory nullable-price PATCH returned ${JSON.stringify(clearedInventory.purchasePrice)} instead of null; repaired local behavior awaits Hosting deployment.`);
    observeCleared("inventory PATCH", clearedInventory, ["warrantyExpiryDate", "notes", "storagePath", "imageUrl"]);
    results.push({ check: "inventory-image", createPersisted: createImagesPersisted, getPersisted: getImagesPersisted, nullablePrice: nullablePricePersisted, returnedPurchasePrice: clearedInventory.purchasePrice });
    } catch (error) {
      if (!isLocal || args.includes("--strict") || !/NoSuchBucket/.test(error?.message ?? "")) throw error;
      localStorageBlocked = true;
      differences.push(`Local signed GCS upload is blocked by NoSuchBucket for ${bucketName()}; independent non-storage CRUD checks continued.`);
      results.push({ check: "local-storage-blocker", signedPut: "404 NoSuchBucket", subsequentStorageChecksSkipped: true });
    }

    await api(token, "POST", "/api/inventory", 422, { name: `${state.marker} invalid`, category: "Electronics", purchasePrice: -1 });
    if (isLocal || args.includes("--strict")) await api(token, "POST", "/api/inventory", 422, { name: `${state.marker} invalid image`, category: "Electronics", imageUrl: 42 });

    const family = (await api(token, "POST", "/api/family", 201, { name: `Native Smoke ${state.marker.slice(-8)}`, relationship: "Other", dateOfBirth: "1990-01-01", notes: "temporary" })).data;
    created.familyMembers.push(family.id);
    const familyPatched = (await api(token, "PATCH", "/api/family", 200, { id: family.id, relationship: "Sibling", notes: "" })).data;
    assert(familyPatched.relationship === "Sibling", "Family edit mismatch");
    observeCleared("family PATCH", familyPatched, ["notes"]);

    const event = (await api(token, "POST", "/api/life-events", 201, { title: `${state.marker} event`, type: "custom", date: "2026-02-01", endDate: "2026-02-02", personName: "Native Smoke", importance: "medium", privacy: "normal", notes: "temporary" })).data;
    created.lifeEvents.push(event.id);
    const eventPatched = (await api(token, "PATCH", "/api/life-events", 200, { id: event.id, location: "Test location", endDate: "", notes: "" })).data;
    assert(eventPatched.location === "Test location", "Life event edit mismatch");
    observeCleared("life-event PATCH", eventPatched, ["endDate", "notes"]);

    const dashboard = (await api(token, "GET", "/api/dashboard", 200)).data;
    const timeline = (await api(token, "GET", "/api/timeline", 200)).data;
    assert(dashboard.counts && dashboard.counts.inventory >= (localStorageBlocked ? 0 : 1) && Array.isArray(timeline), "Dashboard/timeline envelope or aggregate content mismatch");
    assert(timeline.some((item) => item.title?.includes(state.marker)), "Timeline did not include disposable dated records");
    results.push({ check: "aggregates", taskCount: dashboard.counts.tasks, inventoryCount: dashboard.counts.inventory, timelineEvents: timeline.length });
    void db;
  } finally {
    await cleanupApiRecords(token);
    const report = {
      baseUrl,
      liveProject: process.env.FIREBASE_PROJECT_ID ?? process.env.NEXT_PUBLIC_FIREBASE_PROJECT_ID,
      uid: state.uid,
      marker: state.marker,
      totalCalls: results.filter((item) => item.method).length,
      checks: results,
      deploymentDifferences: [...new Set(differences)],
      completedAt: new Date().toISOString(),
    };
    const name = isLocal ? "bff-local-report.json" : "bff-production-report.json";
    const path = await saveJson(name, report);
    console.log(JSON.stringify({ report: path, calls: report.totalCalls, deploymentDifferences: report.deploymentDifferences.length }));
  }
}

async function snapshot() {
  const state = await readState();
  const token = await firebaseToken(state);
  const snapshot = { uid: state.uid, marker: state.marker, baseUrl, collections: {} };
  for (const route of ["tasks", "documents", "subscriptions", "inventory", "family", "life-events", "stream"]) {
    const data = (await api(token, "GET", `/api/${route}`, 200)).data;
    snapshot.collections[route] = data.map((item) => ({ id: item.id, title: item.title ?? item.name ?? item.message, status: item.status, dueDate: item.dueDate, nextBillingDate: item.nextBillingDate, issueDate: item.issueDate, expiryDate: item.expiryDate, recurrenceInterval: item.recurrenceInterval, recurrenceEndDate: item.recurrenceEndDate, notes: item.notes, purchasePrice: item.purchasePrice, storagePath: item.storagePath, imageUrl: item.imageUrl, createdAt: item.createdAt }));
  }
  const notifications = (await api(token, "GET", "/api/notifications/preferences", 200)).data;
  snapshot.notifications = { dailyDigestEnabled: notifications.dailyDigestEnabled, browserPushEnabled: notifications.browserPushEnabled };
  const path = await saveJson(`snapshot-${new URL(baseUrl).hostname.replaceAll(".", "-")}.json`, snapshot);
  console.log(JSON.stringify({ snapshot: path, counts: Object.fromEntries(Object.entries(snapshot.collections).map(([key, values]) => [key, values.length])) }, null, 2));
}

async function cleanup() {
  const state = await readState();
  const db = getFirestore(adminApp());
  const userRef = db.collection("users").doc(state.uid);
  const before = {};
  for (const name of ["tasks", "documents", "subscriptions", "inventory", "familyMembers", "lifeEvents", "streamItems"]) {
    const docs = await userRef.collection(name).listDocuments();
    before[name] = docs.length;
  }
  let knownBuckets = {};
  try { knownBuckets = JSON.parse(await readFile(resolve(evidenceDir, "upload-buckets.json"), "utf8")); } catch {}
  const bucketNames = [...new Set([bucketName(), ...Object.values(knownBuckets)])];
  const storage = getStorage(adminApp());
  const storageErrors = [];
  let objectsBefore = 0;
  for (const name of bucketNames) {
    try { const [objects] = await storage.bucket(name).getFiles({ prefix: `users/${state.uid}/` }); objectsBefore += objects.length; }
    catch (error) { storageErrors.push({ bucket: name, phase: "list-before", message: error.message }); }
  }
  await db.recursiveDelete(userRef);
  for (const name of bucketNames) {
    try { await storage.bucket(name).deleteFiles({ prefix: `users/${state.uid}/` }); }
    catch (error) { storageErrors.push({ bucket: name, phase: "delete", message: error.message }); }
  }
  try { await getAuth(adminApp()).deleteUser(state.uid); }
  catch (error) {
    if (error?.errorInfo?.code !== "auth/user-not-found" && error?.code !== "auth/user-not-found") throw error;
  }
  const userDocGone = !(await userRef.get()).exists;
  const remainingDocuments = {};
  for (const name of ["tasks", "documents", "subscriptions", "inventory", "familyMembers", "lifeEvents", "streamItems"]) {
    const docs = await userRef.collection(name).listDocuments();
    remainingDocuments[name] = docs.length;
  }
  let objectsRemaining = 0;
  for (const name of bucketNames) {
    try { const [remaining] = await storage.bucket(name).getFiles({ prefix: `users/${state.uid}/` }); objectsRemaining += remaining.length; }
    catch (error) { storageErrors.push({ bucket: name, phase: "list-after", message: error.message }); }
  }
  let authGone = false;
  try { await getAuth(adminApp()).getUser(state.uid); } catch (error) { authGone = error?.errorInfo?.code === "auth/user-not-found" || error?.code === "auth/user-not-found"; }
  assert(userDocGone && authGone && objectsRemaining === 0 && Object.values(remainingDocuments).every((count) => count === 0), "Disposable account cleanup verification failed");
  const report = { uid: state.uid, email: state.email, marker: state.marker, deletedDocumentCounts: before, remainingDocuments, bucketsChecked: bucketNames, gcsObjectsBefore: objectsBefore, userDocGone, authGone, gcsObjectsRemaining: objectsRemaining, storageErrors, cleanedAt: new Date().toISOString() };
  const path = await saveJson("cleanup-report.json", report);
  console.log(JSON.stringify({ ...report, report: path }, null, 2));
  await rm(statePath, { force: true });
  console.log("Private credential file removed.");
}

if (!command || !["provision", "rotate-password", "smoke", "snapshot", "mfa-enroll", "prepare-viewer-fixtures", "native-sign-in", "native-mfa-type", "native-wrong-code-check", "native-session-check", "production-viewer-check", "native-tap", "native-assert-text", "native-inspect", "native-viewer-check", "native-invalid-file-check", "native-external-file-check", "invalidate-user", "cleanup"].includes(command)) {
  console.error("Usage: node scripts/android-live-smoke.mjs provision | rotate-password | smoke --base URL [--strict] | snapshot --base URL | mfa-enroll --base URL | prepare-viewer-fixtures --base URL | native-sign-in --device SERIAL | native-mfa-type --device SERIAL [--invalid] | native-wrong-code-check --device SERIAL | native-session-check --device SERIAL [--restart] | production-viewer-check --base URL | native-viewer-check --device SERIAL [--pdf] | native-invalid-file-check --device SERIAL | native-external-file-check --device SERIAL [--pdf] | native-tap --device SERIAL --text LABEL | native-assert-text --device SERIAL --text LABEL | invalidate-user | cleanup");
  process.exit(2);
}

const actions = { provision, "rotate-password": rotatePassword, smoke, snapshot, "mfa-enroll": mfaEnroll, "prepare-viewer-fixtures": prepareViewerFixtures, "native-sign-in": nativeSignIn, "native-mfa-type": nativeMfaType, "native-wrong-code-check": nativeWrongCodeCheck, "native-session-check": nativeSessionCheck, "production-viewer-check": productionViewerCheck, "native-tap": nativeTap, "native-assert-text": nativeAssertText, "native-inspect": nativeInspect, "native-viewer-check": nativeViewerCheck, "native-invalid-file-check": nativeInvalidFileCheck, "native-external-file-check": nativeExternalFileCheck, "invalidate-user": invalidateUser, cleanup };
actions[command]().catch(async (error) => {
  console.error(error?.message ?? String(error));
  process.exitCode = 1;
});
