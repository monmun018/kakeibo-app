const isBrowser = () => typeof window !== "undefined";

const SIDEBAR_KEY = "nav:sidebar";

function read<T>(key: string): T | null {
  if (!isBrowser()) return null;
  const raw = localStorage.getItem(key);
  if (!raw) return null;
  try {
    return JSON.parse(raw) as T;
  } catch {
    return null;
  }
}

function write<T>(key: string, value: T) {
  if (!isBrowser()) return;
  localStorage.setItem(key, JSON.stringify(value));
}

export const navigationState = {
  getSidebarCollapsed() {
    const value = read<boolean>(SIDEBAR_KEY);
    return value === true;
  },
  setSidebarCollapsed(collapsed: boolean) {
    write(SIDEBAR_KEY, collapsed);
  },
  getLastRoute(module: string) {
    return read<string>(`nav:lastRoute:${module}`);
  },
  setLastRoute(module: string, route: string) {
    write(`nav:lastRoute:${module}`, route);
  },
  getScroll(pathname: string) {
    return read<number>(`nav:scroll:${pathname}`);
  },
  setScroll(pathname: string, value: number) {
    write(`nav:scroll:${pathname}`, value);
  },
  getFilters<T>(pathname: string) {
    return read<T>(`nav:filters:${pathname}`);
  },
  setFilters<T>(pathname: string, filters: T) {
    write(`nav:filters:${pathname}`, filters);
  },
};
