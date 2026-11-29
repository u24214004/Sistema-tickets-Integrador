import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import CompaniesPage from "../components/CompaniesPage";
import ProfilePage from "../components/ProfilePage";
import UsersPage from "../components/UsersPage";
import Workspace from "../components/Workspace";
import { generatePassword, meetsPolicy } from "../passwords";
import type { Session, UserAdmin } from "../types";
import { emptyDashboard } from "./fixtures";

const internal: Session = {
  token: "t",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: 1,
    name: "Equipo TechConsulting",
    email: "equipo@demo.local",
    role: "INTERNO",
    companyId: null,
  },
};
const client: Session = {
  ...internal,
  user: {
    id: 3,
    name: "Valeria Mendoza",
    email: "cliente@demo.local",
    role: "CLIENTE",
    companyId: 1,
    companyName: "Andina",
  },
};
const companies = [
  {
    id: 1,
    name: "Andina Industrial S.A.C.",
    ruc: "20100000001",
    users: 2,
    activeTickets: 3,
  },
];
const users: UserAdmin[] = [
  {
    id: 1,
    name: "Equipo TechConsulting",
    email: "equipo@demo.local",
    role: "INTERNO",
    companyId: null,
    companyName: null,
    active: true,
    activeAssigned: 1,
  },
  {
    id: 3,
    name: "Valeria Mendoza",
    email: "cliente@demo.local",
    role: "CLIENTE",
    companyId: 1,
    companyName: "Andina Industrial S.A.C.",
    active: true,
    activeAssigned: 0,
  },
  {
    id: 9,
    name: "Cuenta Antigua",
    email: "antigua@demo.local",
    role: "CLIENTE",
    companyId: 1,
    companyName: "Andina Industrial S.A.C.",
    active: false,
    activeAssigned: 0,
  },
];

function api(
  routes: Record<string, unknown>,
  onWrite?: (url: string, init: RequestInit) => unknown,
) {
  const fetchMock = vi
    .fn()
    .mockImplementation(async (url: string, init?: RequestInit) => {
      if (init?.method && init.method !== "GET" && onWrite) {
        const body = onWrite(url, init);
        return {
          ok: true,
          status: body === undefined ? 204 : 200,
          json: async () => body,
        };
      }
      const key = Object.keys(routes).find((path) => url.endsWith(path));
      return {
        ok: true,
        status: 200,
        json: async () => (key ? routes[key] : []),
      };
    });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

describe("Contraseñas", () => {
  it("genera contraseñas que cumplen la política", () => {
    for (let i = 0; i < 50; i++)
      expect(meetsPolicy(generatePassword())).toBe(true);
    expect(meetsPolicy("corta1")).toBe(false);
    expect(meetsPolicy("solotexto")).toBe(false);
    expect(meetsPolicy("12345678")).toBe(false);
  });
});

describe("Usuarios", () => {
  it("lista cuentas activas y no permite desactivarse a uno mismo", async () => {
    api({ "/users": users, "/companies": companies });
    render(<UsersPage session={internal} onExpired={vi.fn()} />);

    const rows = await screen.findAllByRole("row");
    // Header + two active accounts; the deactivated one is hidden by the default filter.
    expect(rows).toHaveLength(3);
    const self = rows[1];
    expect(within(self).getByText("tú")).toBeVisible();
    expect(
      within(self).queryByRole("button", { name: /Desactivar/ }),
    ).not.toBeInTheDocument();
    expect(
      within(rows[2]).getByRole("button", { name: /Desactivar Valeria/ }),
    ).toBeVisible();
  });

  it("crea un cliente con contraseña inicial generada", async () => {
    const fetchMock = api(
      { "/users": users, "/companies": companies },
      (_url, init) => ({
        ...users[1],
        id: 20,
        ...JSON.parse(String(init.body)),
      }),
    );
    const user = userEvent.setup();
    render(<UsersPage session={internal} onExpired={vi.fn()} />);
    await screen.findAllByRole("row");

    await user.click(screen.getByRole("button", { name: "Nuevo usuario" }));
    const dialog = screen.getByRole("dialog");
    await user.type(
      within(dialog).getByLabelText("Nombre completo"),
      "Ana Ruiz",
    );
    await user.type(within(dialog).getByLabelText("Correo"), "ana@empresa.pe");
    await user.selectOptions(within(dialog).getByLabelText("Empresa"), "1");
    const password = (
      within(dialog).getByLabelText("Contraseña inicial") as HTMLInputElement
    ).value;
    expect(meetsPolicy(password)).toBe(true);
    await user.click(
      within(dialog).getByRole("button", { name: "Crear cuenta" }),
    );

    expect(await screen.findByText(/Cuenta de Ana Ruiz creada/)).toBeVisible();
    const post = fetchMock.mock.calls.find(
      ([, init]) => init?.method === "POST",
    );
    expect(post?.[0]).toBe("/api/users");
    expect(JSON.parse(post?.[1].body)).toEqual({
      name: "Ana Ruiz",
      email: "ana@empresa.pe",
      role: "CLIENTE",
      companyId: 1,
      password,
    });
  });
});

describe("Empresas", () => {
  it("muestra el error de RUC que devuelve la API", async () => {
    const fetchMock = vi
      .fn()
      .mockImplementation(async (_url: string, init?: RequestInit) =>
        init?.method === "POST"
          ? {
              ok: false,
              status: 400,
              json: async () => ({
                message: "Revisa los datos ingresados",
                fields: {
                  ruc: "El RUC debe tener 11 dígitos y empezar con 10 o 20",
                },
              }),
            }
          : { ok: true, status: 200, json: async () => companies },
      );
    vi.stubGlobal("fetch", fetchMock);
    const user = userEvent.setup();
    render(<CompaniesPage session={internal} onExpired={vi.fn()} />);
    expect(
      await screen.findByRole("button", { name: /Editar Andina Industrial/ }),
    ).toBeVisible();

    await user.click(screen.getByRole("button", { name: "Nueva empresa" }));
    // Letters are dropped while typing: the RUC only takes digits.
    await user.type(screen.getByLabelText("RUC"), "30a1");
    expect(screen.getByLabelText("RUC")).toHaveValue("301");
    await user.type(screen.getByLabelText("Razón social"), "Prueba");
    await user.click(screen.getByRole("button", { name: "Registrar" }));
    expect(
      await screen.findByText(
        "El RUC debe tener 11 dígitos y empezar con 10 o 20",
      ),
    ).toBeVisible();
  });
});

describe("Mi perfil", () => {
  it("valida la confirmación y cambia la contraseña", async () => {
    const fetchMock = api({}, () => undefined);
    const user = userEvent.setup();
    render(<ProfilePage session={client} onExpired={vi.fn()} />);
    expect(screen.getByText("Andina")).toBeVisible();

    await user.type(screen.getByLabelText("Contraseña actual"), "Demo2026!");
    await user.type(screen.getByLabelText("Nueva contraseña"), "Nueva2026");
    await user.type(
      screen.getByLabelText("Confirma la nueva contraseña"),
      "Otra2026",
    );
    await user.click(
      screen.getByRole("button", { name: "Cambiar contraseña" }),
    );
    expect(screen.getByRole("alert")).toHaveTextContent("no coincide");
    expect(fetchMock).not.toHaveBeenCalled();

    await user.clear(screen.getByLabelText("Confirma la nueva contraseña"));
    await user.type(
      screen.getByLabelText("Confirma la nueva contraseña"),
      "Nueva2026",
    );
    await user.click(
      screen.getByRole("button", { name: "Cambiar contraseña" }),
    );
    expect(await screen.findByText(/Contraseña actualizada/)).toBeVisible();
    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({
      currentPassword: "Demo2026!",
      newPassword: "Nueva2026",
    });
  });
});

describe("Acceso por rol", () => {
  it("oculta la administración al cliente y bloquea la URL directa", async () => {
    api({ "/dashboard": emptyDashboard });
    window.location.hash = "#/usuarios";
    render(
      <Workspace session={client} onLogout={vi.fn()} onExpired={vi.fn()} />,
    );

    expect(screen.getByRole("alert")).toHaveTextContent(
      "No tienes acceso a esta sección",
    );
    const nav = screen.getByRole("navigation", { name: "Secciones" });
    expect(within(nav).queryByText("Usuarios")).not.toBeInTheDocument();
    expect(within(nav).getByRole("link", { name: /Mi perfil/ })).toBeVisible();
  });

  it("muestra la administración al equipo interno", () => {
    api({ "/dashboard": emptyDashboard });
    render(
      <Workspace session={internal} onLogout={vi.fn()} onExpired={vi.fn()} />,
    );
    const nav = screen.getByRole("navigation", { name: "Secciones" });
    expect(within(nav).getByRole("link", { name: /Empresas/ })).toHaveAttribute(
      "href",
      "#/empresas",
    );
    expect(within(nav).getByRole("link", { name: /Usuarios/ })).toHaveAttribute(
      "href",
      "#/usuarios",
    );
  });
});
