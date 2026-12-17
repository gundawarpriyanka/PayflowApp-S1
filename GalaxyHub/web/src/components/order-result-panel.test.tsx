// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { OrderResultPanel } from "./order-result-panel";
import { presentStatus } from "@/lib/order-status";
import type { Order, OrderStatus } from "@/lib/types";

vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

afterEach(cleanup);

function order(status: OrderStatus): Order {
  return {
    orderId: "GH-ORD-10001",
    status,
    total: 12999900,
    currency: "INR",
    items: [
      {
        sku: "S26U-256GB-TITANIUMBLACK",
        productName: "Galaxy S26 Ultra",
        colour: "Titanium Black",
        storage: "256GB",
        unitPrice: 12999900,
        quantity: 1,
        lineTotal: 12999900,
      },
    ],
  };
}

describe("presentStatus", () => {
  it("maps every order status to a label, tone and actions", () => {
    expect(presentStatus("PAID")).toMatchObject({ title: "Order confirmed", tone: "success", canRetry: false });
    expect(presentStatus("PENDING_PAYMENT")).toMatchObject({ isPending: true, canRetry: false });
    expect(presentStatus("PAYMENT_FAILED")).toMatchObject({ tone: "danger", canRetry: true });
    expect(presentStatus("CANCELLED")).toMatchObject({ title: "Payment cancelled", canRetry: true });
    expect(presentStatus("EXPIRED")).toMatchObject({ canRetry: false, isPending: false });
    expect(presentStatus("SOMETHING_NEW").title).toBe("Order status unavailable");
  });
});

describe("<OrderResultPanel>", () => {
  it("celebrates a paid order with id, items, total and next steps", () => {
    render(<OrderResultPanel order={order("PAID")} />);
    expect(screen.getByTestId("result-title").textContent).toBe("Order confirmed");
    expect(screen.getByText("GH-ORD-10001")).toBeTruthy();
    expect(screen.getByText("Galaxy S26 Ultra")).toBeTruthy();
    expect(screen.getAllByText("₹1,29,999").length).toBeGreaterThan(0);
    expect(screen.getByRole("link", { name: "Continue shopping" }).getAttribute("href")).toBe("/phones");
    expect(screen.getByRole("link", { name: "View orders" }).getAttribute("href")).toBe("/orders");
    expect(screen.queryByRole("button", { name: /try payment again/i })).toBeNull();
  });

  it("shows a confirming state while payment is pending", () => {
    render(<OrderResultPanel order={order("PENDING_PAYMENT")} />);
    expect(screen.getByTestId("result-title").textContent).toBe("Confirming your payment…");
    expect(screen.queryByRole("button", { name: /try payment again/i })).toBeNull();
  });

  it("offers a manual check after polling times out", () => {
    const onCheckAgain = vi.fn();
    render(<OrderResultPanel order={order("PENDING_PAYMENT")} timedOut onCheckAgain={onCheckAgain} />);
    expect(screen.getByTestId("result-title").textContent).toBe("Still waiting for PayFlow");
    fireEvent.click(screen.getByRole("button", { name: /check again/i }));
    expect(onCheckAgain).toHaveBeenCalledOnce();
  });

  it.each([
    ["PAYMENT_FAILED", "Your payment didn't go through"],
    ["CANCELLED", "Payment cancelled"],
  ] as const)("lets the customer retry when %s", (status, title) => {
    const onRetry = vi.fn();
    render(<OrderResultPanel order={order(status)} onRetry={onRetry} />);
    expect(screen.getByTestId("result-title").textContent).toBe(title);
    fireEvent.click(screen.getByRole("button", { name: /try payment again/i }));
    expect(onRetry).toHaveBeenCalledOnce();
  });

  it("explains an expired order without a retry button", () => {
    render(<OrderResultPanel order={order("EXPIRED")} onRetry={() => {}} />);
    expect(screen.getByTestId("result-title").textContent).toBe("This order has expired");
    expect(screen.queryByRole("button", { name: /try payment again/i })).toBeNull();
    expect(screen.getByRole("link", { name: "Shop again" })).toBeTruthy();
  });
});
