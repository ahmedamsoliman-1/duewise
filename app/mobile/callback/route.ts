export const dynamic = "force-dynamic";

/**
 * Android intercepts this verified HTTPS App Link before this response loads.
 * The authorization code is exchanged only by the app using its PKCE verifier.
 */
export function GET() {
  return new Response(
    "<!doctype html><html lang=\"en\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\"><meta name=\"theme-color\" content=\"#0b1523\"><title>Return to Duewise</title><body style=\"margin:0;min-height:100vh;display:grid;place-items:center;background:#0b1523;color:#edf4fc;font:16px system-ui\"><main style=\"text-align:center;padding:24px\"><h1 style=\"font-size:1.4rem\">Return to Duewise</h1><p>Your sign-in is ready. Open Duewise on your Android device to continue.</p></main></body></html>",
    {
      headers: {
        "Content-Type": "text/html; charset=utf-8",
        "Cache-Control": "no-store",
        "Referrer-Policy": "no-referrer"
      }
    }
  );
}
