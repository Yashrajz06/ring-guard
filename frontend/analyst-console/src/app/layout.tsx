import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "RingWatch — Fraud Ring Analyst Console",
  description:
    "Real-Time Fraud Graph Platform: Explainable Cluster Scoring, Evidence Subgraphs & Case Workflow"
};

export default function RootLayout({
  children
}: {
  children: React.ReactNode;
}) {
  return (
    <html lang="en" className="dark">
      <body className="min-h-screen bg-slate-950 text-slate-100 antialiased">
        {children}
      </body>
    </html>
  );
}

