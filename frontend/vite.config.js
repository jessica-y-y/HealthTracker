import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

// Dois destinos de build a partir do mesmo código:
//   - "npm run build"          -> site no GitHub Pages (servido em /HealthTracker/)
//   - "npm run build:android"  -> app Android via Capacitor (arquivos locais, caminho relativo)
export default defineConfig(({ mode }) => {
  const android = mode === "android";

  return {
    plugins: [react()],
    // Necessário para que ethers.js funcione no browser (usa "global" do Node)
    define: {
      global: "globalThis",
      // No APK, qualquer valor embutido no JavaScript pode ser extraído.
      // Por isso o JWT da Pinata nunca entra no build Android: os anexos
      // ficam desativados no app até existir um servidor que guarde a chave.
      ...(android ? { "import.meta.env.VITE_PINATA_JWT": JSON.stringify("") } : {}),
    },
    base: android ? "./" : "/HealthTracker/",
  };
});
