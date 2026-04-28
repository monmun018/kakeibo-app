export type NavItem = {
  id: string;
  href: string;
  labelKey: string;
  headerTitleKey?: string;
  matchPaths?: string[];
  startsWith?: string;
  icon:
    | "dashboard"
    | "transactions"
    | "newTransaction"
    | "calendar"
    | "accounts"
    | "categories"
    | "budgets"
    | "tools"
    | "settings"
    | "importPdf"
    | "receiptOcr";
  desktopGroup?: "primary" | "tools" | "secondary";
  mobileSlot?: "primary" | "more" | "hidden";
};

export type NavGroup = {
  id: string;
  labelKey: string;
  items: NavItem[];
};

function matchesPathname(pathname: string, target: string) {
  if (target.startsWith("=")) return pathname === target.slice(1);
  return pathname === target || pathname.startsWith(`${target}/`);
}

export const navigationGroups: NavGroup[] = [
  {
    id: "overview",
    labelKey: "navGroups.overview",
    items: [
      {
        id: "dashboard",
        href: "/dashboard",
        labelKey: "nav.dashboard",
        headerTitleKey: "nav.dashboard",
        matchPaths: ["/dashboard"],
        icon: "dashboard",
        desktopGroup: "primary",
        mobileSlot: "primary",
      },
    ],
  },
  {
    id: "ledger",
    labelKey: "navGroups.ledger",
    items: [
      {
        id: "new-transaction",
        href: "/transactions/new",
        labelKey: "nav.newTransaction",
        headerTitleKey: "nav.transactions",
        startsWith: "/transactions/new",
        matchPaths: ["/transactions/new"],
        icon: "newTransaction",
        desktopGroup: "secondary",
        mobileSlot: "hidden",
      },
      {
        id: "transactions",
        href: "/transactions",
        labelKey: "nav.transactions",
        headerTitleKey: "nav.transactions",
        matchPaths: ["/transactions"],
        icon: "transactions",
        desktopGroup: "primary",
        mobileSlot: "primary",
      },
      {
        id: "calendar",
        href: "/calendar",
        labelKey: "nav.calendar",
        headerTitleKey: "nav.calendar",
        matchPaths: ["/calendar"],
        icon: "calendar",
        desktopGroup: "primary",
        mobileSlot: "primary",
      },
      {
        id: "accounts",
        href: "/accounts",
        labelKey: "nav.accounts",
        headerTitleKey: "nav.accounts",
        matchPaths: ["/accounts"],
        icon: "accounts",
        desktopGroup: "primary",
        mobileSlot: "primary",
      },
      {
        id: "categories",
        href: "/categories",
        labelKey: "nav.categories",
        headerTitleKey: "nav.categories",
        matchPaths: ["/categories"],
        icon: "categories",
        desktopGroup: "secondary",
        mobileSlot: "more",
      },
      {
        id: "budgets",
        href: "/budgets",
        labelKey: "nav.budgets",
        headerTitleKey: "nav.budgets",
        matchPaths: ["/budgets"],
        icon: "budgets",
        desktopGroup: "secondary",
        mobileSlot: "more",
      },
      {
        id: "settings",
        href: "/settings",
        labelKey: "nav.settings",
        headerTitleKey: "nav.settings",
        matchPaths: ["/settings"],
        icon: "settings",
        desktopGroup: "secondary",
        mobileSlot: "more",
      },
    ],
  },
  {
    id: "tools",
    labelKey: "navGroups.tools",
    items: [
      {
        id: "tools",
        href: "/tools",
        labelKey: "navGroups.tools",
        headerTitleKey: "navGroups.tools",
        matchPaths: ["=/tools"],
        icon: "tools",
        desktopGroup: "secondary",
        mobileSlot: "hidden",
      },
      {
        id: "import-pdf",
        href: "/tools/import-pdf",
        labelKey: "nav.importPdf",
        headerTitleKey: "nav.importPdf",
        startsWith: "/tools/import-pdf",
        matchPaths: ["/import", "/tools/import-pdf"],
        icon: "importPdf",
        desktopGroup: "tools",
        mobileSlot: "more",
      },
      {
        id: "receipt-ocr",
        href: "/tools/receipt-ocr",
        labelKey: "nav.receiptOcr",
        headerTitleKey: "nav.receiptOcr",
        startsWith: "/tools/receipt-ocr",
        matchPaths: ["/tools/receipt-ocr"],
        icon: "receiptOcr",
        desktopGroup: "tools",
        mobileSlot: "more",
      },
    ],
  },
];

export const primaryDesktopNavItems = navigationGroups.flatMap((group) =>
  group.items.filter((item) => item.desktopGroup === "primary" || item.desktopGroup === "secondary"),
);

export const toolsDesktopNavItems = navigationGroups.flatMap((group) =>
  group.items.filter((item) => item.desktopGroup === "tools"),
);

export const primaryMobileNavItems = navigationGroups.flatMap((group) =>
  group.items.filter((item) => item.mobileSlot === "primary"),
);

export const moreMobileNavItems = navigationGroups.flatMap((group) =>
  group.items.filter((item) => item.mobileSlot === "more"),
);

export const shellUtilityLinks = [{ id: "profile", href: "/profile", labelKey: "nav.profile" }] as const;

export function isNavItemActive(pathname: string, item: NavItem) {
  if (item.matchPaths) return item.matchPaths.some((path) => matchesPathname(pathname, path));
  if (matchesPathname(pathname, item.href)) return true;
  if (item.startsWith && matchesPathname(pathname, item.startsWith)) return true;
  return false;
}

export function resolveActiveNavItem(pathname: string, items = navigationGroups.flatMap((group) => group.items)) {
  return items
    .filter((item) => isNavItemActive(pathname, item))
    .sort((left, right) => right.href.length - left.href.length)[0];
}
