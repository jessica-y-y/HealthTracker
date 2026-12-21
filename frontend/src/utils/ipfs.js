/**
 * utils/ipfs.js
 *
 * Upload e download de arquivos criptografados via IPFS (Pinata free tier).
 *
 * O QUE É IPFS?
 *   IPFS (InterPlanetary File System) é uma rede descentralizada de arquivos.
 *   Em vez de um servidor central, os arquivos são identificados pelo seu
 *   conteúdo (CID = Content Identifier). Qualquer um pode hospedar um arquivo.
 *
 * O QUE É PINATA?
 *   Pinata é um serviço que "pina" (mantém disponível) seus arquivos no IPFS.
 *   Free tier: 1 GB de armazenamento, sem cartão de crédito.
 *
 * SEGURANÇA:
 *   O arquivo é criptografado com AES-256 ANTES do upload.
 *   O Pinata recebe apenas bytes sem sentido — sem acesso ao conteúdo real.
 */

const PINATA_UPLOAD_URL = "https://api.pinata.cloud/pinning/pinFileToIPFS";
const PINATA_GATEWAY    = "https://gateway.pinata.cloud/ipfs";

import { Capacitor } from "@capacitor/core";
import { derivarChave } from "./crypto.js";

/**
 * Criptografa um arquivo e faz upload para IPFS via Pinata.
 *
 * @param {File}   arquivo         Arquivo selecionado pelo usuário
 * @param {string} materialChave   Material de chave da wallet (endereço no site, assinatura no app)
 * @param {string} pinataJwt       JWT da Pinata (do .env do frontend)
 * @returns {{ cid, cidHash, urlGateway }}
 */
export async function uploadArquivoCriptografado(arquivo, materialChave, pinataJwt) {
  if (!pinataJwt) {
    throw new Error(
      "VITE_PINATA_JWT não configurado. " +
      "Cadastre em app.pinata.cloud e adicione ao frontend/.env"
    );
  }

  // 1. Lê o arquivo como ArrayBuffer
  const buffer = await arquivo.arrayBuffer();

  // 2. Criptografa o arquivo antes do upload
  const chave = await derivarChave(materialChave);
  const iv    = crypto.getRandomValues(new Uint8Array(12));
  const cifrado = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv }, chave, buffer
  );

  // Combina IV + ciphertext
  const combinado = new Uint8Array(12 + cifrado.byteLength);
  combinado.set(iv, 0);
  combinado.set(new Uint8Array(cifrado), 12);

  // 3. Cria o FormData para envio ao Pinata
  const formData = new FormData();
  const blob = new Blob([combinado], { type: "application/octet-stream" });
  formData.append("file", blob, `ht_enc_${Date.now()}`);
  formData.append("pinataMetadata", JSON.stringify({
    name: `healthtracker_${arquivo.name}_${Date.now()}`
  }));
  formData.append("pinataOptions", JSON.stringify({ cidVersion: 1 }));

  // 4. Envia para o Pinata
  const resposta = await fetch(PINATA_UPLOAD_URL, {
    method: "POST",
    headers: { Authorization: `Bearer ${pinataJwt}` },
    body: formData,
  });

  if (!resposta.ok) {
    const erro = await resposta.text();
    throw new Error(`Pinata retornou erro: ${erro}`);
  }

  const { IpfsHash: cid } = await resposta.json();

  // 5. Gera SHA-256 do CID para registrar on-chain
  const cidHash = "0x" + Array.from(
    new Uint8Array(
      await crypto.subtle.digest("SHA-256", new TextEncoder().encode(cid))
    )
  ).map((b) => b.toString(16).padStart(2, "0")).join("");

  return {
    cid,
    cidHash,
    urlGateway: `${PINATA_GATEWAY}/${cid}`,
    nomeOriginal: arquivo.name,
  };
}

/**
 * Baixa e descriptografa um arquivo do IPFS.
 *
 * @param {string} cid             CID IPFS do arquivo
 * @param {string} materialChave   Material de chave da wallet (endereço no site, assinatura no app)
 * @param {string} nomeArquivo     Nome para o download
 */
export async function baixarArquivoDecriptografado(cid, materialChave, nomeArquivo) {
  const resposta = await fetch(`${PINATA_GATEWAY}/${cid}`);
  if (!resposta.ok) throw new Error("Arquivo não encontrado no IPFS");

  const combinado   = new Uint8Array(await resposta.arrayBuffer());
  const iv          = combinado.slice(0, 12);
  const ciphertext  = combinado.slice(12);

  const chave = await derivarChave(materialChave);
  const decifrado = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv }, chave, ciphertext
  );

  const nome = nomeArquivo || "arquivo_saude";

  // No app Android não existe "download" de navegador: o arquivo é gravado
  // no cache do app e entregue à folha de compartilhamento do Android,
  // de onde a pessoa abre, salva ou envia para outro app.
  if (Capacitor.isNativePlatform()) {
    const { Filesystem, Directory } = await import("@capacitor/filesystem");
    const { Share } = await import("@capacitor/share");
    const { uri } = await Filesystem.writeFile({
      path: nome,
      data: bytesParaBase64(new Uint8Array(decifrado)),
      directory: Directory.Cache,
    });
    await Share.share({ title: nome, url: uri });
    return;
  }

  // Força o download no browser
  const url = URL.createObjectURL(new Blob([decifrado]));
  const a   = document.createElement("a");
  a.href     = url;
  a.download = nome;
  a.click();
  URL.revokeObjectURL(url);
}

/** Converte bytes em base64 em blocos, para não estourar a pilha com arquivos grandes. */
function bytesParaBase64(bytes) {
  let binario = "";
  const BLOCO = 0x8000;
  for (let i = 0; i < bytes.length; i += BLOCO) {
    binario += String.fromCharCode(...bytes.subarray(i, i + BLOCO));
  }
  return btoa(binario);
}
