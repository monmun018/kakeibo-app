import type { MetadataRoute } from "next";

export default function manifest(): MetadataRoute.Manifest {
  return {
    name: "Kakeibo",
    short_name: "Kakeibo",
    description: "Kakeibo personal finance manager",
    start_url: "/",
    scope: "/",
    display: "standalone",
    background_color: "#f5f6f2",
    theme_color: "#17755f",
    icons: [
      {
        src: "/icons/kakeibo-192.png",
        sizes: "192x192",
        type: "image/png",
        purpose: "any",
      },
      {
        src: "/icons/kakeibo-512.png",
        sizes: "512x512",
        type: "image/png",
        purpose: "any",
      },
    ],
  };
}
