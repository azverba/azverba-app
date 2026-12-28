import "./globals.css";
import "./learn-for-work.css";
import "./azverba.css";
import "./work.css";
import { Providers } from "@/lib/i18n";
export const metadata = {
  title: "Azverba",
  description: "Personalized English for Quality Engineers",
};
export default function RootLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return (
    <html lang="en">
      <body>
        <Providers>{children}</Providers>
      </body>
    </html>
  );
}
