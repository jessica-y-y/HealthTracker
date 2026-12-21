import { useState, useCallback, useRef } from "react";
import { ethers } from "ethers";
import { Capacitor } from "@capacitor/core";
import dadosContrato from "../utils/contract.json";

/**
 * useWallet — hook React para gerenciar a conexão com a carteira
 *
 * O QUE É UM HOOK?
 *   Em React, hooks são funções que começam com "use" e permitem
 *   que componentes tenham estado e efeitos colaterais.
 *   Este hook encapsula toda a lógica de conexão com a carteira.
 *
 * DUAS PLATAFORMAS, DOIS CAMINHOS:
 *   - Site (navegador): a extensão MetaMask injeta window.ethereum na página.
 *     O material de chave é o endereço da wallet, como na versão do hackathon,
 *     para os registros já salvos no navegador continuarem legíveis.
 *   - App Android (Capacitor): não existe extensão de navegador. A conexão
 *     usa WalletConnect, que abre o app da MetaMask no celular e volta.
 *     O material de chave é a ASSINATURA de uma mensagem fixa: só quem tem
 *     a chave privada consegue produzi-la, então só o dono decifra os dados.
 *
 * Nos dois casos o resto do app recebe o mesmo formato: um provider
 * EIP-1193 embrulhado pelo ethers.BrowserProvider.
 */

const NATIVO = Capacitor.isNativePlatform();
const SEPOLIA = 11155111;
const RPC_SEPOLIA = "https://ethereum-sepolia-rpc.publicnode.com";
const WC_PROJECT_ID = import.meta.env.VITE_WALLETCONNECT_PROJECT_ID || "";

// Mensagem assinada para gerar a chave no app.
// NÃO ALTERAR: mudar qualquer caractere muda a chave, e os registros
// cifrados com a mensagem antiga deixam de ser legíveis.
export const MENSAGEM_CHAVE =
  "HealthTracker\n\n" +
  "Assine para gerar a chave que cifra o seu historico de saude neste aparelho.\n" +
  "Esta assinatura nao envia transacao e nao gasta saldo.\n\n" +
  "Versao da chave: 1";

// Métodos que exigem a pessoa aprovar algo na carteira.
const METODOS_COM_APROVACAO = new Set([
  "personal_sign",
  "eth_sign",
  "eth_signTypedData_v4",
  "eth_sendTransaction",
  "wallet_switchEthereumChain",
  "wallet_addEthereumChain",
]);

/**
 * Leva a pessoa para o app da MetaMask.
 * Com "uri", abre o pedido de pareamento do WalletConnect;
 * sem "uri", só traz a MetaMask para frente para aprovar um pedido pendente.
 * No Capacitor, navegar para um endereço externo abre o app correspondente
 * no Android, em vez de carregar a página dentro do HealthTracker.
 */
function abrirMetaMask(uri) {
  window.location.href = uri
    ? `https://metamask.app.link/wc?uri=${encodeURIComponent(uri)}`
    : "https://metamask.app.link/";
}

async function criarProviderWalletConnect() {
  // Import dinâmico: a biblioteca só é carregada no app, não no site.
  const { EthereumProvider } = await import("@walletconnect/ethereum-provider");

  const wc = await EthereumProvider.init({
    projectId: WC_PROJECT_ID,
    optionalChains: [SEPOLIA],
    rpcMap: { [SEPOLIA]: RPC_SEPOLIA },
    showQrModal: false, // no celular não há QR code: o link abre a MetaMask direto
    metadata: {
      name: "HealthTracker",
      description: "Histórico de saúde com criptografia local e prova de integridade na Sepolia",
      url: "https://jessica-y-y.github.io/HealthTracker/",
      icons: [],
    },
  });

  wc.on("display_uri", (uri) => abrirMetaMask(uri));

  // Cada pedido que precisa de aprovação (assinatura, transação) leva a
  // pessoa até a MetaMask; ao aprovar, ela volta para o HealthTracker.
  const requestOriginal = wc.request.bind(wc);
  wc.request = (args, ...resto) => {
    const resposta = requestOriginal(args, ...resto);
    if (METODOS_COM_APROVACAO.has(args?.method)) {
      setTimeout(() => abrirMetaMask(), 400);
    }
    return resposta;
  };

  return wc;
}

export function useWallet() {
  const [conta, setConta]                 = useState(null);  // endereço conectado
  const [materialChave, setMaterialChave] = useState(null);  // base da chave AES
  const [contrato, setContrato]           = useState(null);  // instância do contrato
  const [erro, setErro]                   = useState(null);  // mensagem de erro
  const [loading, setLoading]             = useState(false); // estado de carregamento
  const wcRef = useRef(null);                                 // provider WalletConnect (app)

  /**
   * Conecta a carteira e valida que está na rede Sepolia.
   */
  const conectar = useCallback(async () => {
    setErro(null);

    if (!NATIVO && !window.ethereum) {
      setErro(
        "MetaMask não encontrada! " +
        "Instale em metamask.io e recarregue a página."
      );
      return;
    }
    if (NATIVO && !WC_PROJECT_ID) {
      setErro(
        "Este APK foi gerado sem o Project ID do WalletConnect (Reown). " +
        "Configure VITE_WALLETCONNECT_PROJECT_ID e gere o app novamente."
      );
      return;
    }

    try {
      setLoading(true);

      // Provider EIP-1193: extensão no site, WalletConnect no app
      let eip1193;
      if (NATIVO) {
        if (!wcRef.current) wcRef.current = await criarProviderWalletConnect();
        eip1193 = wcRef.current;
        // Reaproveita a sessão salva; só pareia de novo se não houver uma
        if (!eip1193.session) await eip1193.connect();
      } else {
        eip1193 = window.ethereum;
      }

      // "Provider" — objeto que fala com a blockchain através da carteira
      let provider = new ethers.BrowserProvider(eip1193);

      // Pede ao usuário para aprovar a conexão
      const contas = await provider.send("eth_requestAccounts", []);

      // Verifica se está na rede Sepolia (chainId = 11155111)
      let rede = await provider.getNetwork();
      if (rede.chainId !== BigInt(SEPOLIA) && NATIVO) {
        // No app, tenta trocar de rede pela própria carteira
        await eip1193.request({
          method: "wallet_switchEthereumChain",
          params: [{ chainId: ethers.toQuantity(SEPOLIA) }],
        });
        provider = new ethers.BrowserProvider(eip1193);
        rede = await provider.getNetwork();
      }
      if (rede.chainId !== BigInt(SEPOLIA)) {
        setErro(
          "Por favor, troque para a rede Sepolia Testnet na MetaMask.\n" +
          "Clique na rede atual > Sepolia. Se não aparecer: " +
          "Configurações > Redes avançadas > Mostrar testnets."
        );
        return;
      }

      // "Signer" = conta que vai assinar (autorizar) as transações
      const signer = await provider.getSigner();

      // Material de chave: assinatura no app, endereço no site (ver topo do arquivo).
      // A assinatura fica só na memória; nunca é salva nem enviada.
      const material = NATIVO
        ? await signer.signMessage(MENSAGEM_CHAVE)
        : contas[0];

      // Cria a instância do contrato para chamar suas funções
      const instanciaContrato = new ethers.Contract(
        dadosContrato.enderecoContrato,   // endereço na Sepolia
        dadosContrato.abi,                // mapa das funções
        signer                            // quem vai assinar as transações
      );

      setConta(contas[0]);
      setMaterialChave(material);
      setContrato(instanciaContrato);

    } catch (e) {
      if (e.code === 4001 || e.code === "ACTION_REJECTED") {
        setErro("Conexão ou assinatura recusada. Toque em 'Conectar' novamente.");
      } else {
        setErro("Erro ao conectar: " + (e.shortMessage || e.message));
      }
    } finally {
      setLoading(false);
    }
  }, []);

  /**
   * Desconecta. No site, só limpa o estado local (a extensão continua
   * conectada ao site). No app, encerra também a sessão do WalletConnect.
   */
  const desconectar = useCallback(async () => {
    setConta(null);
    setMaterialChave(null);
    setContrato(null);
    if (NATIVO && wcRef.current?.session) {
      try { await wcRef.current.disconnect(); } catch { /* sessão já encerrada */ }
    }
  }, []);

  const nomeCarteira = NATIVO ? "carteira" : "MetaMask";

  return { conta, materialChave, contrato, erro, loading, conectar, desconectar, nomeCarteira };
}
