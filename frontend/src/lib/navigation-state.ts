const isBrowser = () => typeof window !== "undefined";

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
