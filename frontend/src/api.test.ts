import { describe, expect, it } from "vitest";
import { buildQuery, errorMessage } from "./api";

describe("buildQuery", () => {
  it("skips undefined and empty values", () => {
    expect(buildQuery({ a: 1, b: undefined, c: "" })).toBe("?a=1");
  });
  it("returns empty string when nothing is set", () => {
    expect(buildQuery({})).toBe("");
  });
  it("url-encodes values", () => {
    expect(buildQuery({ q: "100% done" })).toBe("?q=100%25+done");
  });
});

describe("errorMessage", () => {
  it("joins validation messages", () => {
    expect(errorMessage({ messages: ["A", "B"] }, "x")).toBe("A. B");
  });
  it("uses single message", () => {
    expect(errorMessage({ message: "Nope" }, "x")).toBe("Nope");
  });
  it("falls back for unknown bodies", () => {
    expect(errorMessage(null, "fallback")).toBe("fallback");
  });
});
