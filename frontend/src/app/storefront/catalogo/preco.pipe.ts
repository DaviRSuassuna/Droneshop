import { Pipe, PipeTransform } from '@angular/core';

const formato = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });

/** Preço da vitrine como no protótipo: "R$ 12.499" (centavos só quando existem). */
@Pipe({ name: 'preco' })
export class PrecoPipe implements PipeTransform {
  transform(valor: number | null | undefined): string {
    // "R$ 89,90" mantém os centavos; "R$ 12.499,00" vira "R$ 12.499"
    return valor === null || valor === undefined ? '' : formato.format(valor).replace(/,00$/, '');
  }
}
