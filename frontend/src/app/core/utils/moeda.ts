const BRL = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });

/** Valor em reais como no protótipo: "R$ 1.234,56", e "R$ 12.499" sem centavos; null vira traço. */
export function reais(valor: number | null | undefined): string {
  return valor == null ? '—' : BRL.format(valor).replace(/,00$/, '');
}
