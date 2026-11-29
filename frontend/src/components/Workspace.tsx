import { useEffect } from "react";
import { useRoute } from "../router";
import type { Session } from "../types";
import BagsPage from "./BagsPage";
import CompaniesPage from "./CompaniesPage";
import HomePage from "./HomePage";
import MyHoursPage from "./MyHoursPage";
import ProfilePage from "./ProfilePage";
import SettlementPage from "./SettlementPage";
import TicketsPage from "./TicketsPage";
import UsersPage from "./UsersPage";
import {
  Sidebar,
  Topbar,
  internalOnlyPages,
  pageTitles,
} from "./WorkspaceChrome";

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
  const allowed =
    session.user.role === "INTERNO" || !internalOnlyPages.includes(route.page);
  useEffect(() => {
    document.title = `${pageTitles[route.page]} · TechConsulting`;
    // A new section starts at the top instead of keeping the previous page's scroll.
    window.scrollTo?.(0, 0);
  }, [route.page]);
  const props = { session, onExpired };
  return (
    <div className="app-layout">
      <Sidebar active={route.page} user={session.user} />
      <div className="workspace">
        <Topbar user={session.user} page={route.page} onLogout={onLogout} />
        {!allowed ? (
          <main className="dashboard">
            <div className="table-message" role="alert">
              <h3>No tienes acceso a esta sección</h3>
              <p>
                Es exclusiva del equipo de TechConsulting.{" "}
                <a href="#/inicio">Volver al inicio</a>
              </p>
            </div>
          </main>
        ) : route.page === "tickets" ? (
          <TicketsPage {...props} route={route} />
        ) : route.page === "horas" ? (
          <MyHoursPage {...props} />
        ) : route.page === "bolsas" ? (
          <BagsPage {...props} />
        ) : route.page === "liquidacion" ? (
          <SettlementPage {...props} />
        ) : route.page === "empresas" ? (
          <CompaniesPage {...props} />
        ) : route.page === "usuarios" ? (
          <UsersPage {...props} />
        ) : route.page === "perfil" ? (
          <ProfilePage {...props} />
        ) : (
          <HomePage {...props} />
        )}
      </div>
    </div>
  );
}
