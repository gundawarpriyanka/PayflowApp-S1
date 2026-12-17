import { defineConfig, devices } from "@playwright/test";

/**
 * End-to-end tests across BOTH companies:
 *   GalaxyHub store (http://localhost:3000)  ->  PayFlow hosted checkout (http://localhost:3100)
 * Prerequisites: PayFlow and GalaxyHub are running (scripts\start-all.ps1 in each repo) and
 * payflow\scripts\seed-demo.ps1 has onboarded GalaxyHub.
 */
export default defineConfig({
  testDir: "./tests",
  timeout: 90_000,
  expect: { timeout: 15_000 },
  fullyParallel: false,
  workers: 1,
  retries: 0,
  reporter: [["list"], ["html", { open: "never" }]],
  use: {
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
    video: "off",
    actionTimeout: 15_000,
    navigationTimeout: 30_000,
  },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
});
