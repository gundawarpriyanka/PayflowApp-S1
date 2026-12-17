import { expect, type Page } from "@playwright/test";

export const STORE = process.env.GALAXYHUB_URL ?? "http://localhost:3000";
export const PAYFLOW = process.env.PAYFLOW_WEB_URL ?? "http://localhost:3100";

export const MERCHANT = { email: "merchant@galaxyhub.local", password: "Merchant@12345" };
export const ADMIN = { email: "admin@payflow.local", password: "Admin@12345" };

/** Registers a brand-new GalaxyHub customer (unique e-mail per run). */
export async function registerCustomer(page: Page) {
  const email = `e2e.${Date.now()}.${Math.floor(Math.random() * 1e6)}@example.com`;
  await page.goto(`${STORE}/register`);
  await page.getByLabel(/name/i).first().fill("Asha Kumar");
  await page.getByLabel(/email/i).fill(email);
  await page.getByLabel(/mobile/i).fill("9876543210");
  await page.getByLabel(/^password/i).fill("Customer@123");
  await page.getByRole("button", { name: /create account|register|sign up/i }).click();
  await expect(page).not.toHaveURL(/\/register/);
  return email;
}

/** Adds one in-stock variant of a phone to the cart from its product page. */
export async function addPhoneToCart(page: Page, slug: string) {
  await page.goto(`${STORE}/phones/${slug}`);
  await page.getByRole("button", { name: /add to (cart|bag)/i }).click();
  await expect(page.getByText(/added/i).first()).toBeVisible();
}

/** Fills the delivery address and goes to PayFlow's hosted checkout. */
export async function checkoutToPayFlow(page: Page) {
  await page.goto(`${STORE}/checkout`);
  const fullName = page.getByLabel(/full name|name/i).first();
  if (await fullName.isEditable()) await fullName.fill("Asha Kumar");
  await page.getByLabel(/mobile/i).fill("9876543210");
  await page.getByLabel(/^address/i).first().fill("12 MG Road");
  await page.getByLabel(/city/i).fill("Bengaluru");
  await page.getByLabel(/state/i).selectOption({ label: "Karnataka" });
  await page.getByLabel(/pin/i).fill("560001");
  await page.getByRole("button", { name: /pay/i }).click();
  await page.waitForURL(`${PAYFLOW}/checkout/**`);
  await expect(page.getByText(/GalaxyHub/).first()).toBeVisible();
}

/** Pays on PayFlow's hosted checkout with a test UPI id. */
export async function payWithUpi(page: Page, upiId: string) {
  await page.getByRole("tab", { name: /upi/i }).click().catch(() => {});
  await page.getByPlaceholder("yourname@bank").fill(upiId);
  await page.getByRole("button", { name: /^pay\b/i }).click();
}

/** Pays on PayFlow's hosted checkout with a test card. */
export async function payWithCard(page: Page, cardNumber: string) {
  await page.getByRole("tab", { name: /card/i }).click();
  await page.getByLabel("Card number").fill(cardNumber);
  await page.getByLabel("Expiry date").fill("12 / 30");
  await page.getByLabel("CVC").fill("123");
  await page.getByRole("button", { name: /^pay\b/i }).click();
}

export async function portalLogin(page: Page, who: { email: string; password: string }) {
  await page.goto(`${PAYFLOW}/login`);
  await page.getByLabel(/email/i).fill(who.email);
  await page.getByLabel(/password/i).fill(who.password);
  await page.getByRole("button", { name: /sign in|log in/i }).click();
}
