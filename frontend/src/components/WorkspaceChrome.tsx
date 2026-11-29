import type { Page } from "../router";
import type { User } from "../types";

const pages: { page: Page; label: string; icon: string }[] = [
  { page: "inicio", label: "Inicio", icon: "◫" },
  { page: "tickets", label: "Tickets de soporte", icon: "▤" },
];

export const pageTitles: Record<Page, string> = {
  inicio: "Inicio",
  tickets: "Tickets",
};

export function Sidebar({ active }: { active: Page }) {
  return (
    <aside className="sidebar">
      <div className="brand">
        <span className="brand-mark">tc</span>
        <span>
          TechConsulting<span className="brand-sub">MESA DE SERVICIO</span>
        </span>
      </div>
      <div className="nav-caption">ESPACIO DE TRABAJO</div>
      <nav aria-label="Secciones">
        {pages.map((item) => (
          <a
            key={item.page}
            href={`#/${item.page}`}
            className={`nav-item${item.page === active ? " active" : ""}`}
            aria-current={item.page === active ? "page" : undefined}
          >
            <span aria-hidden="true">{item.icon}</span> {item.label}
            {item.page === active ? <span className="nav-indicator" /> : null}
          </a>
        ))}
      </nav>
      <div className="sidebar-bottom">
        <span className="connection-dot" /> Portal de atención ERP / TI
      </div>
    </aside>
  );
}
export function Topbar({
  user,
  page,
  onLogout,
}: {
  user: User;
  page: Page;
  onLogout: () => void;
}) {
  return (
    <header className="topbar">
      <span>
        Mesa de servicio{" "}
        <span className="breadcrumb">/ {pageTitles[page]}</span>
      </span>
      <nav className="mobile-nav" aria-label="Secciones (móvil)">
        {pages.map((item) => (
          <a
            key={item.page}
            href={`#/${item.page}`}
            aria-current={item.page === page ? "page" : undefined}
          >
            {pageTitles[item.page]}
          </a>
        ))}
      </nav>
      <div className="user-menu">
        <span className="avatar">{user.name.slice(0, 1)}</span>
        <div>
          <strong>{user.name}</strong>
          <small>
            {user.role === "INTERNO"
              ? "Equipo de consultoría"
              : "Cliente corporativo"}
          </small>
        </div>
        <button className="logout" onClick={onLogout}>
          Salir
        </button>
      </div>
    </header>
  );
}
