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
    | "profile"
    | "importPdf"
    | "receiptOcr"
    | "bank"
    | "inbox";
  desktopGroup?: "primary" | "secondary" | "utility" | "hidden";
  mobileSlot?: "primary" | "more" | "hidden";
  children?: NavChildItem[];
};

export type NavChildItem = {
  id: string;
  href: string;
  labelKey: string;
  headerTitleKey?: string;
  matchPaths?: string[];
  startsWith?: string;
};

export type ActionNavItem = Pick<NavItem, "id" | "href" | "labelKey" | "icon">;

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
        desktopGroup: "hidden",
        mobileSlot: "hidden",
      },
      {
        id: "transactions",
        href: "/transactions",
        labelKey: "nav.transactions",
        headerTitleKey: "nav.transactions",
        matchPaths: ["/transactions", "/tools/csv", "/tools/export"],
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
        id: "budgets",
        href: "/budgets",
        labelKey: "nav.budgets",
        headerTitleKey: "nav.budgets",
        matchPaths: ["/budgets"],
        icon: "budgets",
        desktopGroup: "primary",
        mobileSlot: "more",
      },
      {
        id: "accounts",
        href: "/accounts",
        labelKey: "nav.accounts",
        headerTitleKey: "nav.accounts",
        matchPaths: ["/accounts"],
        icon: "accounts",
        desktopGroup: "primary",
        mobileSlot: "more",
      },
      {
        id: "categories",
        href: "/budgets",
        labelKey: "nav.categories",
        headerTitleKey: "nav.categories",
        matchPaths: ["/categories"],
        icon: "categories",
        desktopGroup: "hidden",
        mobileSlot: "hidden",
      },
    ],
  },
  {
    id: "tools",
    labelKey: "navGroups.tools",
    items: [
      {
        id: "intake",
        href: "/tools/receipt-ocr",
        labelKey: "nav.intake",
        headerTitleKey: "nav.intake",
        matchPaths: ["/tools/receipt-ocr", "/tools/mail-import", "/tools/import-pdf", "/import"],
        icon: "inbox",
        desktopGroup: "secondary",
        mobileSlot: "more",
      },
      {
        id: "bank-integration",
        href: "/banks",
        labelKey: "nav.bankIntegration",
        headerTitleKey: "nav.bankIntegration",
        startsWith: "/banks",
        matchPaths: ["/banks"],
        icon: "bank",
        desktopGroup: "secondary",
        mobileSlot: "more",
      },
      {
        id: "import-pdf",
        href: "/tools/import-pdf",
        labelKey: "nav.importPdf",
        headerTitleKey: "nav.intake",
        startsWith: "/tools/import-pdf",
        matchPaths: ["/import", "/tools/import-pdf"],
        icon: "importPdf",
        desktopGroup: "hidden",
        mobileSlot: "hidden",
      },
      {
        id: "import-pdf-start",
        href: "/tools/import-pdf/start",
        labelKey: "nav.importIcPdf",
        headerTitleKey: "nav.importIcPdf",
        matchPaths: ["/tools/import-pdf/start"],
        icon: "importPdf",
        desktopGroup: "hidden",
        mobileSlot: "hidden",
      },
      {
        id: "csv-import",
        href: "/tools/csv",
        labelKey: "csvImport.title",
        headerTitleKey: "csvImport.title",
        matchPaths: ["/tools/csv"],
        icon: "importPdf",
        desktopGroup: "hidden",
        mobileSlot: "hidden",
      },
      {
        id: "export-data",
        href: "/tools/export",
        labelKey: "exportPage.title",
        headerTitleKey: "exportPage.title",
        matchPaths: ["/tools/export"],
        icon: "importPdf",
        desktopGroup: "hidden",
        mobileSlot: "hidden",
      },
      {
        id: "backup-data",
        href: "/tools/backup",
        labelKey: "backupPage.title",
        headerTitleKey: "backupPage.title",
        matchPaths: ["/tools/backup"],
        icon: "settings",
        desktopGroup: "hidden",
        mobileSlot: "hidden",
      },
      {
        id: "mail-import",
        href: "/tools/mail-import",
        labelKey: "nav.intake",
        headerTitleKey: "nav.intake",
        matchPaths: ["/tools/mail-import"],
        icon: "inbox",
        desktopGroup: "hidden",
        mobileSlot: "hidden",
      },
      {
        id: "receipt-ocr",
        href: "/tools/receipt-ocr",
        labelKey: "nav.receiptOcr",
        headerTitleKey: "nav.intake",
        startsWith: "/tools/receipt-ocr",
        matchPaths: ["/tools/receipt-ocr"],
        icon: "receiptOcr",
        desktopGroup: "hidden",
        mobileSlot: "hidden",
      },
    ],
  },
  {
    id: "system",
    labelKey: "navGroups.system",
    items: [
      {
        id: "settings",
        href: "/settings",
        labelKey: "nav.settings",
        headerTitleKey: "nav.settings",
        matchPaths: ["/settings", "/tools/backup"],
        icon: "settings",
        desktopGroup: "hidden",
        mobileSlot: "more",
      },
      {
        id: "profile",
        href: "/settings",
        labelKey: "nav.profile",
        headerTitleKey: "nav.profile",
        matchPaths: ["/profile"],
        icon: "profile",
        desktopGroup: "hidden",
        mobileSlot: "hidden",
      },
    ],
  },
];

export const primaryDesktopNavItems = navigationGroups.flatMap((group) =>
  group.items.filter((item) => item.desktopGroup === "primary"),
);

export const secondaryDesktopNavItems = navigationGroups.flatMap((group) =>
  group.items.filter((item) => item.desktopGroup === "secondary"),
);

export const utilityDesktopNavItems = navigationGroups.flatMap((group) =>
  group.items.filter((item) => item.desktopGroup === "utility"),
);

export const primaryMobileNavItems = navigationGroups.flatMap((group) =>
  group.items.filter((item) => item.mobileSlot === "primary"),
);

const allNavigationItems = navigationGroups.flatMap((group) => group.items);
const navigationItemsById = new Map(allNavigationItems.map((item) => [item.id, item]));

export const moreMobileNavItems = ["accounts", "budgets", "intake", "bank-integration", "settings"]
  .map((id) => navigationItemsById.get(id))
  .filter((item): item is NavItem => Boolean(item));

export const mobileAddItems: ActionNavItem[] = [
  {
    id: "add-transaction",
    href: "/transactions/new",
    labelKey: "nav.addTransaction",
    icon: "newTransaction",
  },
  {
    id: "scan-receipt",
    href: "/tools/receipt-ocr",
    labelKey: "nav.scanReceipt",
    icon: "receiptOcr",
  },
  {
    id: "import-ic-pdf",
    href: "/tools/import-pdf/start",
    labelKey: "nav.importIcPdf",
    icon: "importPdf",
  },
];

// Compatibility aliases for the current shell. Phase 1 shell integration removes them.
export const toolsDesktopNavItems = navigationGroups.flatMap((group) =>
  group.items.filter((item) => item.id === "import-pdf" || item.id === "receipt-ocr"),
);
export const shellUtilityLinks = utilityDesktopNavItems;

export function isNavItemActive(pathname: string, item: NavItem) {
  if (item.matchPaths) return item.matchPaths.some((path) => matchesPathname(pathname, path));
  if (matchesPathname(pathname, item.href)) return true;
  if (item.startsWith && matchesPathname(pathname, item.startsWith)) return true;
  if (item.children) {
    return item.children.some(
      (child) =>
        matchesPathname(pathname, child.href) ||
        (child.startsWith && matchesPathname(pathname, child.startsWith)) ||
        (child.matchPaths && child.matchPaths.some((path) => matchesPathname(pathname, path))),
    );
  }
  return false;
}

function activeMatchScore(pathname: string, item: NavItem): number {
  if (matchesPathname(pathname, item.href)) return 1000 + item.href.length;
  const matchedPaths = (item.matchPaths ?? []).filter((path) => matchesPathname(pathname, path));
  const longestMatch = matchedPaths.reduce((max, path) => Math.max(max, path.length), 0);
  return longestMatch || item.href.length;
}

export function resolveActiveNavItem(pathname: string, items = allNavigationItems) {
  return items
    .filter((item) => isNavItemActive(pathname, item))
    .sort((left, right) => activeMatchScore(pathname, right) - activeMatchScore(pathname, left))[0];
}

function matchesNavChild(pathname: string, child: NavChildItem) {
  if (child.matchPaths) return child.matchPaths.some((path) => matchesPathname(pathname, path));
  if (matchesPathname(pathname, child.href)) return true;
  if (child.startsWith && matchesPathname(pathname, child.startsWith)) return true;
  return false;
}

/**
 * Resolves the fallback i18n title key for a protected route so the shell header stays
 * persistently visible with the destination title while route segments transition or stream.
 */
export function resolveRouteHeaderTitleKey(pathname: string): string | null {
  if (!pathname) return null;
  const activeItem = resolveActiveNavItem(pathname);
  if (!activeItem) return null;

  if (activeItem.children) {
    const activeChild = activeItem.children
      .filter((child) => matchesNavChild(pathname, child))
      .sort((left, right) => right.href.length - left.href.length)[0];
    if (activeChild) {
      return activeChild.headerTitleKey ?? activeChild.labelKey;
    }
  }

  return activeItem.headerTitleKey ?? activeItem.labelKey;
}
