export type NavItem = {
  href: string;
  labelKey: string;
  startsWith?: string;
  icon: "dashboard" | "transactions" | "newTransaction" | "calendar" | "accounts" | "categories" | "budgets" | "import";
};

export type NavGroup = {
  id: string;
  labelKey: string;
  items: NavItem[];
};

export const navigationGroups: NavGroup[] = [
  {
    id: "overview",
    labelKey: "navGroups.overview",
    items: [{ href: "/dashboard", labelKey: "nav.dashboard", icon: "dashboard" }],
  },
  {
    id: "ledger",
    labelKey: "navGroups.ledger",
    items: [
      { href: "/transactions/new", labelKey: "nav.newTransaction", startsWith: "/transactions/new", icon: "newTransaction" },
      { href: "/transactions", labelKey: "nav.transactionHistory", icon: "transactions" },
      { href: "/calendar", labelKey: "nav.calendar", icon: "calendar" },
      { href: "/accounts", labelKey: "nav.accounts", icon: "accounts" },
      { href: "/categories", labelKey: "nav.categories", icon: "categories" },
      { href: "/budgets", labelKey: "nav.budgets", icon: "budgets" },
    ],
  },
  {
    id: "tools",
    labelKey: "navGroups.tools",
    items: [
      { href: "/tools/import-pdf", labelKey: "nav.importPdf", startsWith: "/tools/import-pdf", icon: "import" },
      { href: "/tools/receipt-ocr", labelKey: "nav.receiptOcr", startsWith: "/tools/receipt-ocr", icon: "import" },
    ],
  },
];

export function isNavItemActive(pathname: string, item: NavItem) {
  if (pathname === item.href) return true;
  if (item.startsWith && pathname.startsWith(item.startsWith)) return true;
  return false;
}
