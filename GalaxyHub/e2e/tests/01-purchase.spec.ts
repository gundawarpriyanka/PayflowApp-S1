import { expect, test } from "@playwright/test";
import {
  STORE, PAYFLOW, addPhoneToCart, checkoutToPayFlow, payWithCard, payWithUpi, registerCustomer,
} from "./helpers";

test.describe("Customer buys a phone on GalaxyHub and pays with PayFlow", () => {
  test("successful UPI payment redirects back and confirms the order", async ({ page }) => {
    await registerCustomer(page);
    await addPhoneToCart(page, "galaxy-s26");
    await page.goto(STORE);
    await page.waitForLoadState("networkidle");
    await page.screenshot({ path: "test-results/store-home.png" });
    await checkoutToPayFlow(page);
    await page.screenshot({ path: "test-results/payflow-checkout.png" });

    await payWithUpi(page, "success@payflow");
    await expect(page.getByText(/payment successful/i)).toBeVisible();

    // PayFlow automatically sends the customer back to GalaxyHub ...
    await page.waitForURL(`${STORE}/orders/**/result**`, { timeout: 30_000 });
    // ... and GalaxyHub confirms the order only after checking with PayFlow server-side.
    await expect(page.getByText(/order confirmed/i)).toBeVisible({ timeout: 30_000 });
    await page.screenshot({ path: "test-results/order-confirmed.png", fullPage: true });
  });

  test("declined test card shows a failure and lets the customer retry", async ({ page }) => {
    await registerCustomer(page);
    await addPhoneToCart(page, "galaxy-s25-fe");
    await checkoutToPayFlow(page);

    await payWithCard(page, "4000 0000 0000 0002");
    await expect(page.getByText(/payment (failed|declined)/i).first()).toBeVisible();

    await page.waitForURL(`${STORE}/orders/**/result**`, { timeout: 30_000 });
    await expect(page.getByText(/payment (failed|declined|didn.t go through)/i).first()).toBeVisible({ timeout: 30_000 });
    await expect(page.getByRole("button", { name: /try (payment )?again|retry/i })).toBeVisible();
  });

  test("a real-looking card number is rejected (no real card data accepted)", async ({ page }) => {
    await registerCustomer(page);
    await addPhoneToCart(page, "galaxy-s26");
    await checkoutToPayFlow(page);
    await payWithCard(page, "5555 5555 5555 4444");
    await expect(page.getByText(/test card/i).first()).toBeVisible();
    expect(page.url()).toContain(`${PAYFLOW}/checkout/`);
  });
});
