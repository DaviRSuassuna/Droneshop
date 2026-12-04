/**
 * Condições de pagamento do protótipo, iguais às do backend (pagamento/model/CondicoesPagamento.java):
 * Pix com 5% de desconto e cartão sem juros com o número de parcelas pela faixa de valor.
 */
export const PERCENTUAL_PIX = 5;

const INTEIRO = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 0 });

/** Abaixo de R$ 300 só à vista; 6x até R$ 2 mil; 10x até R$ 4 mil; depois 12x. */
export function maxParcelas(valor: number | null | undefined): number {
  const v = valor ?? 0;
  if (v < 300) return 1;
  if (v < 2000) return 6;
  if (v < 4000) return 10;
  return 12;
}

/** Opções do checkout: o máximo da faixa, 6x e à vista. */
export function opcoesParcelas(valor: number | null | undefined): number[] {
  const max = maxParcelas(valor);
  return [...new Set([max, 6, 1])].filter((n) => n <= max);
}

export function descontoPix(valor: number): number {
  return Math.round(valor * PERCENTUAL_PIX) / 100;
}

export function valorNoPix(valor: number): number {
  return Math.round((valor - descontoPix(valor)) * 100) / 100;
}

/** Valor sem centavos, como nas linhas de condição do protótipo: "R$ 1.041". */
export function reaisInteiro(valor: number): string {
  return `R$ ${INTEIRO.format(Math.floor(valor))}`;
}

/** "12× R$ 1.041 sem juros", ou "à vista no Pix" quando não parcela. */
export function textoParcelas(valor: number | null | undefined): string {
  const v = valor ?? 0;
  const n = maxParcelas(v);
  return n > 1 ? `${n}× ${reaisInteiro(v / n)} sem juros` : 'à vista no Pix';
}

/** Linha da página de produto: "12× R$ 1.041 sem juros · R$ 11.874 no Pix". */
export function textoCondicoes(valor: number | null | undefined): string {
  const v = valor ?? 0;
  const pix = `${reaisInteiro(valorNoPix(v))} no Pix`;
  return maxParcelas(v) > 1 ? `${textoParcelas(v)} · ${pix}` : pix;
}
