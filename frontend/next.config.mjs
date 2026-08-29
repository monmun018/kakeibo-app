/** @type {import('next').NextConfig} */
const nextConfig = {
  reactStrictMode: true,
  output: "standalone",

  // ── Performance: React Compiler ──
  // Automatic memoization — eliminates manual useMemo/useCallback overhead
  reactCompiler: true,

  // ── Performance: Tree-shake barrel exports ──
  // Reduces bundle size for packages with large barrel re-exports
  experimental: {
    optimizePackageImports: [
      "lucide-react",
      "date-fns",
      "recharts",
      "@headlessui/react",
      "clsx",
      "react-hook-form",
    ],
  },
};

export default nextConfig;
