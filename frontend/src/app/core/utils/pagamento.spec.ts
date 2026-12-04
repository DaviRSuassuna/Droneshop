import { maxParcelas, opcoesParcelas, textoCondicoes, textoParcelas, valorNoPix } from './pagamento';

describe('condições de pagamento', () => {
  it('parcelas pela faixa de valor, como no protótipo', () => {
    expect(maxParcelas(189)).toBe(1);
    expect(maxParcelas(690)).toBe(6);
    expect(maxParcelas(3150)).toBe(10);
    expect(maxParcelas(4290)).toBe(12);
    expect(opcoesParcelas(15181)).toEqual([12, 6, 1]);
  });

  it('textos do protótipo', () => {
    expect(textoParcelas(3150)).toBe('10× R$ 315 sem juros');
    expect(textoParcelas(189)).toBe('à vista no Pix');
    expect(textoCondicoes(12499)).toBe('12× R$ 1.041 sem juros · R$ 11.874 no Pix');
    expect(valorNoPix(15181)).toBeCloseTo(14421.95, 2);
  });
});
