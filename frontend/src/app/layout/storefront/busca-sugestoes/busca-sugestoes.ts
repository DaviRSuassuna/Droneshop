import { Component, computed, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { ProdutoLojaItem } from '../../../core/models/loja.model';
import { LojaService } from '../../../core/services/loja.service';
import { PrecoPipe } from '../../../storefront/catalogo/preco.pipe';

/**
 * E. Busca com sugestões (protótipo: navbar-aceternity.js): ao focar a busca do menu aparecem
 * os mais buscados; digitando, os produtos cujo nome contém o termo, com o trecho em âmbar.
 * Setas escolhem, Enter abre o produto escolhido (sem escolha, o Enter segue para /busca).
 * O catálogo vem uma vez da API e o filtro é local: digitar não grava termo buscado (#43).
 */
@Component({
  selector: 'app-busca-sugestoes',
  imports: [RouterLink, PrecoPipe],
  template: `
    <div class="ac-sug" role="listbox" [class.on]="aberta()">
      @if (!termo()) {
        <span class="lbl" style="padding: 8px 10px 4px">Mais buscados</span>
      }
      @for (p of lista(); track p.id; let i = $index) {
        <a
          role="option"
          [class.sel]="i === selecionada()"
          [attr.aria-selected]="i === selecionada()"
          [routerLink]="['/produto', p.slug]"
          (mousedown)="$event.preventDefault()"
          (click)="fechar()"
        >
          @if (p.imagemPrincipal) {
            <img [src]="p.imagemPrincipal" alt="" />
          } @else {
            <span class="ph"></span>
          }
          <span
            >@if (partes(p.nome); as t) {
              {{ t[0] }}<mark>{{ t[1] }}</mark>{{ t[2] }}
            } @else {
              {{ p.nome }}
            }<small
              >{{ p.tipo.nome === 'DRONE' ? (p.marca?.nome ?? 'Drone') : 'Acessório' }} ·
              {{ p.precoMinimo | preco }}</small
            ></span
          >
        </a>
      } @empty {
        <div class="vazio">Nada encontrado. Tente "Falcon" ou "bateria".</div>
      }
    </div>
  `,
})
export class BuscaSugestoes {
  /** Campo de busca do menu ao qual as sugestões se prendem. */
  readonly campo = input.required<HTMLInputElement>();

  private readonly loja = inject(LojaService);
  private readonly router = inject(Router);
  private readonly produtos = signal<ProdutoLojaItem[] | null>(null);

  readonly termo = signal('');
  readonly aberta = signal(false);
  readonly selecionada = signal(-1);

  readonly lista = computed(() => {
    const todos = this.produtos() ?? [];
    const q = normalizar(this.termo());
    return q ? todos.filter((p) => normalizar(p.nome).includes(q)).slice(0, 6) : todos.slice(0, 4);
  });

  ngOnInit(): void {
    const campo = this.campo();
    campo.setAttribute('autocomplete', 'off');
    campo.addEventListener('focus', () => this.abrir());
    campo.addEventListener('input', () => this.abrir());
    campo.addEventListener('blur', () => setTimeout(() => this.fechar(), 150));
    campo.addEventListener('keydown', (e) => this.teclas(e));
  }

  /** "Falcon X2" com termo "x2" -> ["Falcon ", "X2", ""] para marcar o trecho. */
  partes(nome: string): [string, string, string] | null {
    const q = normalizar(this.termo());
    const i = q ? normalizar(nome).indexOf(q) : -1;
    return i < 0 ? null : [nome.slice(0, i), nome.slice(i, i + q.length), nome.slice(i + q.length)];
  }

  fechar(): void {
    this.aberta.set(false);
    this.selecionada.set(-1);
  }

  private abrir(): void {
    this.termo.set(this.campo().value.trim());
    this.selecionada.set(-1);
    this.aberta.set(true);
    if (this.produtos() === null) {
      this.produtos.set([]);
      this.loja.listarProdutos({ ordem: 'lancamento' }, 0, 60).subscribe({
        next: (p) => this.produtos.set(p.items),
        error: () => this.produtos.set(null),
      });
    }
  }

  private teclas(e: KeyboardEvent): void {
    const n = this.lista().length;
    if (!this.aberta() || !n) return;
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      this.selecionada.update((s) => (s + (e.key === 'ArrowDown' ? 1 : -1) + n) % n);
    } else if (e.key === 'Enter' && this.selecionada() >= 0) {
      e.preventDefault();
      const p = this.lista()[this.selecionada()];
      this.fechar();
      this.campo().blur();
      void this.router.navigate(['/produto', p.slug]);
    } else if (e.key === 'Escape') {
      this.fechar();
    }
  }
}

function normalizar(s: string): string {
  return s
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .toLowerCase();
}
