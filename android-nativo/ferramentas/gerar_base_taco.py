#!/usr/bin/env python3
"""Gera nucleo/src/main/resources/taco.json a partir da planilha oficial da TACO.

Planilha: https://nepa.unicamp.br/publicacoes/tabela-taco-excel/
Uso: python3 gerar_base_taco.py Taco-4a-Edicao.xlsx (precisa do pacote openpyxl)

Regras, conforme a legenda da própria planilha:
- "Tr" (traço) vira 0.
- "NA" (não aplicável, como fibra em carne) vira 0. Sem isto, quem come carne, ovo e leite
  nunca teria dados suficientes de fibra para uma comparação.
- "*" (em reavaliação) e célula vazia (análise não solicitada) ficam FORA do arquivo:
  sem dado não é zero.
- Médias levemente negativas de carboidrato (calculado por diferença) viram 0.
"""
import json
import sys
from pathlib import Path

import openpyxl

COLUNAS = {
    3: ("ENERGIA", 0), 5: ("PROTEINA", 2), 6: ("GORDURA", 2), 8: ("CARBOIDRATO", 2),
    9: ("FIBRA", 2), 11: ("CALCIO", 1), 16: ("FERRO", 2), 17: ("SODIO", 1),
}
ROTULOS = {3: "Energia", 5: "Proteína", 6: "Lipídeos", 9: "Fibra", 11: "Cálcio", 16: "Ferro", 17: "Sódio"}

planilha = openpyxl.load_workbook(sys.argv[1], data_only=True).worksheets[0]
linhas = list(planilha.iter_rows(values_only=True))

# Se a Unicamp mudar as colunas, é melhor parar do que trocar um nutriente por outro.
cabecalho = [" ".join(str(l[c] or "") for l in linhas[:3]) for c in range(20)]
for coluna, rotulo in ROTULOS.items():
    assert rotulo in cabecalho[coluna], f"coluna {coluna} deveria ser {rotulo}: {cabecalho[coluna]!r}"

alimentos, categoria = [], ""
for linha in linhas[3:]:
    numero, nome = linha[0], linha[1]
    if isinstance(numero, str) and nome is None and all(v is None for v in linha[2:12]):
        categoria = numero.strip()
        continue
    if not isinstance(numero, (int, float)) or not isinstance(nome, str):
        continue
    nutrientes = {}
    for coluna, (chave, casas) in COLUNAS.items():
        valor = linha[coluna]
        if isinstance(valor, str):
            valor = valor.strip()
            if valor in ("*", ""):
                continue
            assert valor in ("Tr", "NA"), f"valor inesperado em {nome}: {valor!r}"
            valor = 0
        if valor is None:
            continue
        arredondado = round(max(valor, 0), casas)
        nutrientes[chave] = int(arredondado) if arredondado == int(arredondado) else arredondado
    alimentos.append({"id": int(numero), "nome": " ".join(nome.split()), "categoria": categoria, "n": nutrientes})

assert len(alimentos) == 597, f"esperados 597 alimentos, lidos {len(alimentos)}"
assert [a["id"] for a in alimentos] == list(range(1, 598)), "numeração fora de sequência"

destino = Path(__file__).resolve().parent.parent / "nucleo/src/main/resources/taco.json"
fonte = "Tabela Brasileira de Composição de Alimentos (TACO), 4ª edição, NEPA/Unicamp, 2011"
itens = ",\n".join(json.dumps(a, ensure_ascii=False, separators=(",", ":")) for a in alimentos)
destino.write_text(f'{{"fonte":"{fonte}","alimentos":[\n{itens}\n]}}\n', encoding="utf-8")
print(f"{len(alimentos)} alimentos em {destino}")
