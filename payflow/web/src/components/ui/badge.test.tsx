import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { StatusBadge, toneFor } from "./badge";

describe("StatusBadge", () => {
  it("maps statuses to the agreed colours", () => {
    expect(toneFor("SUCCEEDED")).toBe("green");
    expect(toneFor("FAILED")).toBe("red");
    expect(toneFor("PENDING")).toBe("amber");
    expect(toneFor("CANCELLED")).toBe("gray");
    expect(toneFor("REQUIRES_PAYMENT_METHOD")).toBe("blue");
    expect(toneFor("PROCESSING")).toBe("blue");
    expect(toneFor("REVIEW")).toBe("amber");
    expect(toneFor("BLOCK")).toBe("red");
    expect(toneFor("something-new")).toBe("gray");
  });

  it("renders a readable label with the tone classes", () => {
    render(<StatusBadge status="REQUIRES_PAYMENT_METHOD" />);
    const badge = screen.getByText("Awaiting payment");
    expect(badge).toHaveClass("bg-sky-50");
  });

  it("renders a dash when there is no status", () => {
    render(<StatusBadge status={null} />);
    expect(screen.getByText("—")).toBeInTheDocument();
  });
});
