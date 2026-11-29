import type { Page } from "../router";
import type { User } from "../types";

interface NavItem {
  page: Page;
  label: string;
  icon: string;
  internalOnly?: boolean;
}

const groups: { caption: string; items: NavItem[] }[] = [
  {
    caption: "ESPACIO DE TRABAJO",
    items: [
      { page: "inicio", label: "Inicio", icon: "◫" },
      { page: "tickets", label: "Tickets de soporte", icon: "▤" },
      { page: "horas", label: "Mis horas", icon: "◷", internalOnly: true },
    ],
  },
  {
    caption: "HORAS Y FACTURACIÓN",
    items: [
      {
        page: "bolsas",
        label: "Bolsas de horas",
        icon: "▥",
        internalOnly: true,
      },
      { page: "liquidacion", label: "Liquidación", icon: "▧" },
    ],
  },
  {
    caption: "ADMINISTRACIÓN",
    items: [
      { page: "empresas", label: "Empresas", icon: "▦", internalOnly: true },
      { page: "usuarios", label: "Usuarios", icon: "◉", internalOnly: true },
    ],
  },
  {
    caption: "CUENTA",
    items: [{ page: "perfil", label: "Mi perfil", icon: "◌" }],
  },
];

export const pageTitles: Record<Page, string> = {
  inicio: "Inicio",
  tickets: "Tickets",
  horas: "Mis horas",
  bolsas: "Bolsas de horas",
  liquidacion: "Liquidación",
  empresas: "Empresas",
  usuarios: "Usuarios",
  perfil: "Mi perfil",
};

export const internalOnlyPages: Page[] = [
  "horas",
  "bolsas",
  "empresas",
  "usuarios",
];

function visibleGroups(user: User) {
  return groups
    .map((group) => ({
      ...group,
      items: group.items.filter(
        (item) => !item.internalOnly || user.role === "INTERNO",
      ),
    }))
    .filter((group) => group.items.length > 0);
}

export function Sidebar({ active, user }: { active: Page; user: User }) {
  return (
    <aside className="sidebar">
      <div className="brand">
        <span className="brand-mark">tc</span>
        <span>
          TechConsulting<span className="brand-sub">MESA DE SERVICIO</span>
        </span>
      </div>
      <nav aria-label="Secciones">
        {visibleGroups(user).map((group) => (
          <div key={group.caption} className="nav-group">
            <div className="nav-caption">{group.caption}</div>
            {group.items.map((item) => (
              <a
                key={item.page}
                href={`#/${item.page}`}
                className={`nav-item${item.page === active ? " active" : ""}`}
                aria-current={item.page === active ? "page" : undefined}
              >
                <span aria-hidden="true">{item.icon}</span> {item.label}
                {item.page === active ? (
                  <span className="nav-indicator" />
                ) : null}
              </a>
            ))}
          </div>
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
        {visibleGroups(user)
          .flatMap((group) => group.items)
          .map((item) => (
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
        <a className="user-link" href="#/perfil" title="Mi perfil">
          <span className="avatar">{user.name.slice(0, 1)}</span>
          <span>
            <strong>{user.name}</strong>
            <small>
              {user.role === "INTERNO"
                ? "Equipo de consultoría"
                : "Cliente corporativo"}
            </small>
          </span>
        </a>
        <button className="logout" onClick={onLogout}>
          Salir
        </button>
      </div>
    </header>
  );
}
