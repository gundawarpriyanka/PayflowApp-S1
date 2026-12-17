import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, fireEvent, render, screen } from "@testing-library/react";
import { ResultScreen } from "./result-screen";

describe("ResultScreen", () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  const url = "http://localhost:3000/orders/GH-ORD-10001/result?payment_id=PAY-1&status=SUCCEEDED";

  it("shows success, counts down and redirects after 3 seconds", () => {
    const navigate = vi.fn();
    render(<ResultScreen status="SUCCEEDED" paymentId="PAY-1" merchantName="GalaxyHub" amount={13999900} redirectUrl={url} navigate={navigate} />);
    expect(screen.getByRole("heading", { name: "Payment successful" })).toBeInTheDocument();
    expect(screen.getByText("₹1,39,999.00 paid to GalaxyHub")).toBeInTheDocument();
    expect(screen.getByText(/Returning to GalaxyHub in 3s/)).toBeInTheDocument();

    act(() => vi.advanceTimersByTime(2900));
    expect(navigate).not.toHaveBeenCalled();
    act(() => vi.advanceTimersByTime(200));
    expect(navigate).toHaveBeenCalledWith(url);
  });

  it("lets the customer return immediately", () => {
    const navigate = vi.fn();
    render(<ResultScreen status="SUCCEEDED" paymentId="PAY-1" merchantName="GalaxyHub" redirectUrl={url} navigate={navigate} />);
    fireEvent.click(screen.getByRole("button", { name: "Return now" }));
    expect(navigate).toHaveBeenCalledWith(url);
  });

  it("waits about 4 seconds on failure and shows the failure message", () => {
    const navigate = vi.fn();
    render(
      <ResultScreen status="FAILED" paymentId="PAY-2" merchantName="GalaxyHub" failureMessage="Card declined by issuer" redirectUrl={url} navigate={navigate} />,
    );
    expect(screen.getByText("Card declined by issuer")).toBeInTheDocument();
    act(() => vi.advanceTimersByTime(3500));
    expect(navigate).not.toHaveBeenCalled();
    act(() => vi.advanceTimersByTime(600));
    expect(navigate).toHaveBeenCalledTimes(1);
  });

  it("does not redirect when there is no safe URL", () => {
    const navigate = vi.fn();
    render(<ResultScreen status="PENDING" paymentId="PAY-3" merchantName="GalaxyHub" redirectUrl={null} navigate={navigate} />);
    expect(screen.getByText("You can close this window.")).toBeInTheDocument();
    act(() => vi.advanceTimersByTime(10000));
    expect(navigate).not.toHaveBeenCalled();
  });
});
