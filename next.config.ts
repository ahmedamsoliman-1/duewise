import { withSentryConfig } from "@sentry/nextjs/config";
import type { NextConfig } from "next";
import path from "path";

const nextConfig: NextConfig = {
  outputFileTracingRoot: path.join(__dirname),
  experimental: {
    serverActions: {
      bodySizeLimit: "8mb"
    }
  }
};

export default withSentryConfig(nextConfig, {
  org: "aamsdn",
  project: "duewise",

  // Build-time auth token for source-map upload (set in Vercel, never committed)
  authToken: process.env.SENTRY_AUTH_TOKEN,

  // Upload a wider set of client files for readable production stack traces
  widenClientFileUpload: true,

  // Only print upload logs in CI
  silent: !process.env.CI,
});
