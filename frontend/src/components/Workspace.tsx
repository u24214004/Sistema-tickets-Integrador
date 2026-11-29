import { useEffect } from "react";
import { useRoute } from "../router";
import type { Session } from "../types";
import HomePage from "./HomePage";
import TicketsPage from "./TicketsPage";
import { Sidebar, Topbar, pageTitles } from "./WorkspaceChrome";

export default function Workspace({
  session,
  onLogout,
  onExpired,
}: {
  session: Session;
  onLogout: () => void;
  onExpired: () => void;
}) {
  const route = useRoute();
  useEffect(() => {
    document.title = `${pageTitles[route.page]} · TechConsulting`;
    // A new section starts at the top instead of keeping the previous page's scroll.
    window.scrollTo?.(0, 0);
  }, [route.page]);
  return (
    <div className="app-layout">
      <Sidebar active={route.page} />
      <div className="workspace">
        <Topbar user={session.user} page={route.page} onLogout={onLogout} />
        {route.page === "tickets" ? (
          <TicketsPage session={session} route={route} onExpired={onExpired} />
        ) : (
          <HomePage session={session} onExpired={onExpired} />
        )}
      </div>
    </div>
  );
}
