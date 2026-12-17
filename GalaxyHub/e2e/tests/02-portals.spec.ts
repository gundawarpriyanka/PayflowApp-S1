import { expect, test } from "@playwright/test";
import { ADMIN, MERCHANT, PAYFLOW, portalLogin } from "./helpers";

// Runs after 01-purchase.spec.ts (files run in name order), so the merchant has payments to show.
test.describe("PayFlow portals", () => {
  test("merchant sees its dashboard, payments and developer keys", async ({ page }) => {
    await portalLogin(page, MERCHANT);
    await page.waitForURL(`${PAYFLOW}/dashboard**`);
    await expect(page.getByText(/total volume/i).first()).toBeVisible();
    // KPI values come from analytics + ledger services: wait until real rupee figures render.
    await expect(page.getByText(/₹\s?[\d,]+/).first()).toBeVisible();
    await page.waitForLoadState("networkidle");
    await page.screenshot({ path: "test-results/merchant-dashboard.png", fullPage: true });

    await page.goto(`${PAYFLOW}/dashboard/payments`);
    await expect(page.getByText(/PAY-/).first()).toBeVisible();

    await page.goto(`${PAYFLOW}/dashboard/developers`);
    await expect(page.getByText(/pk_test_/).first()).toBeVisible();
    // The secret key is never shown again after creation.
    await expect(page.getByText(/sk_test_[A-Za-z0-9]{20,}/)).toHaveCount(0);
  });

  test("merchant cannot open the admin portal", async ({ page }) => {
    await portalLogin(page, MERCHANT);
    await page.waitForURL(`${PAYFLOW}/dashboard**`);
    await page.goto(`${PAYFLOW}/admin`);
    await expect(page).not.toHaveURL(/\/admin$/);
  });

  test("admin sees platform overview, fraud review and ledger", async ({ page }) => {
    await portalLogin(page, ADMIN);
    await page.waitForURL(`${PAYFLOW}/admin**`);
    await page.screenshot({ path: "test-results/admin-overview.png", fullPage: true });

    await page.goto(`${PAYFLOW}/admin/fraud`);
    await expect(page.getByText(/review/i).first()).toBeVisible();
    await page.screenshot({ path: "test-results/admin-fraud.png", fullPage: true });

    await page.goto(`${PAYFLOW}/admin/ledger`);
    await expect(page.getByText(/trial balance/i).first()).toBeVisible();
  });
});
