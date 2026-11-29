import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterEach } from "vitest";
afterEach(() => {
  cleanup();
  sessionStorage.clear();
});
afterEach(() => {
  // Routes live in the URL hash; start every test on the home page.
  window.location.hash = "";
});
// jsdom does not implement scrolling; navigation scrolls to the top on every page change.
window.scrollTo = () => {};
