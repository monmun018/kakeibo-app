import "./globals.css";
import { Space_Grotesk } from "next/font/google";
import type { ReactNode } from "react";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationProvider } from "../components/notification-provider";

const spaceGrotesk = Space_Grotesk({
  subsets: ["latin"],
  weight: ["400", "500", "600", "700"],
  variable: "--font-space-grotesk",
});

export const metadata = {
  title: "Kakeibo",
  description: "Kakeibo MVP",
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="en" className="bg-slate-50">
      <body className={`${spaceGrotesk.variable} min-h-screen bg-slate-50 text-slate-900`}>
        <I18nProvider>
          <NotificationProvider>{children}</NotificationProvider>
        </I18nProvider>
      </body>
    </html>
  );
}
