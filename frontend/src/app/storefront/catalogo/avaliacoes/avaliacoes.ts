import { HttpErrorResponse } from '@angular/common/http';
import { Component, ElementRef, computed, effect, inject, input, signal, viewChild } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable, concatMap, from, of, toArray } from 'rxjs';
import { AvisoService } from '../../../core/services/aviso.service';
import { AnexoService } from '../../../core/services/anexo.service';
import { AuthService } from '../../../core/services/auth.service';
import { AvaliacaoService, AvaliacoesProduto } from '../../../core/services/avaliacao.service';

const VAZIO: AvaliacoesProduto = { media: null, quantidade: 0, itens: [] };

/** Seção "Avaliações" da página do produto (#39, protótipo produto.html#avaliacoes). */
@Component({
  selector: 'app-avaliacoes',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './avaliacoes.html',
  styleUrl: './avaliacoes.scss',
})
export class Avaliacoes {
  private readonly avisos = inject(AvisoService);
  private readonly service = inject(AvaliacaoService);
  private readonly anexos = inject(AnexoService);
  private readonly auth = inject(AuthService);
  private readonly fb = inject(FormBuilder);

  readonly slug = input.required<string>();
  readonly nome = input.required<string>();
  readonly drone = input(true);
  /** Rótulo da versão aberta no grupo; com ele aparece o filtro "Todas as versões · Só <versão>". */
  readonly versao = input<string | null>(null);

  readonly dados = signal<AvaliacoesProduto>(VAZIO);
  readonly somenteEsta = signal(false);
  readonly logado = signal(this.auth.temPapel('CLIENTE'));
  readonly aviso = signal<string | null>(null);
  readonly enviando = signal(false);
  readonly arquivos = signal<File[]>([]);
  readonly notas = [5, 4, 3, 2, 1];
  readonly usos = ['Filmagem e viagem', 'Trabalho profissional', 'Inspeção', 'Mapeamento'];

  private readonly dialogo = viewChild<ElementRef<HTMLDialogElement>>('dlg');

  readonly form = this.fb.nonNullable.group({
    nota: [5, [Validators.required, Validators.min(1), Validators.max(5)]],
    titulo: ['', [Validators.required, Validators.maxLength(120)]],
    comentario: ['', [Validators.required, Validators.maxLength(2000)]],
    usoPrincipal: ['Filmagem e viagem'],
  });

  /** Barras de 5 a 1 estrela: quantidade e largura relativa à maior. */
  readonly barras = computed(() => {
    const d = this.dados();
    const contagem =
      d.distribuicao ?? this.notas.map((n) => d.itens.filter((a) => a.nota === n).length);
    const maior = Math.max(1, ...contagem);
    return this.notas.map((n, i) => ({ nota: n, quantidade: contagem[i] ?? 0, largura: ((contagem[i] ?? 0) / maior) * 100 }));
  });

  constructor() {
    effect(() => this.carregar(this.slug(), this.somenteEsta()));
  }

  estrelas(nota: number): string {
    const n = Math.round(nota);
    return '★'.repeat(n) + '☆'.repeat(5 - n);
  }

  media(): string {
    const m = this.dados().media;
    return m === null ? '—' : m.toLocaleString('pt-BR', { minimumFractionDigits: 1, maximumFractionDigits: 1 });
  }

  /** "há 3 semanas", "há 1 mês", como nos cartões do protótipo. */
  ha(data: string): string {
    const dias = Math.max(0, Math.floor((Date.now() - new Date(data).getTime()) / 86400000));
    if (dias < 1) return 'hoje';
    if (dias < 7) return `há ${dias} ${dias === 1 ? 'dia' : 'dias'}`;
    if (dias < 30) {
      const s = Math.floor(dias / 7);
      return `há ${s} ${s === 1 ? 'semana' : 'semanas'}`;
    }
    if (dias < 365) {
      const m = Math.floor(dias / 30);
      return `há ${m} ${m === 1 ? 'mês' : 'meses'}`;
    }
    const a = Math.floor(dias / 365);
    return `há ${a} ${a === 1 ? 'ano' : 'anos'}`;
  }

  carregar(slug: string, somenteEsta: boolean): void {
    this.service.doProduto(slug, somenteEsta).subscribe({
      next: (d) => this.dados.set(d?.itens ? d : VAZIO),
      error: () => this.dados.set(VAZIO),
    });
  }

  abrir(): void {
    this.aviso.set(null);
    this.dialogo()?.nativeElement.showModal();
  }

  fechar(): void {
    this.dialogo()?.nativeElement.close();
  }

  escolherArquivos(lista: FileList | null): void {
    const arquivos = Array.from(lista ?? []).slice(0, 5);
    if (arquivos.some((a) => a.size > 50 * 1024 * 1024)) {
      this.aviso.set('Cada arquivo pode ter até 50 MB.');
      return;
    }
    this.arquivos.set(arquivos);
  }

  enviar(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.enviando()) {
      this.aviso.set('Dê a nota, o título e o comentário.');
      return;
    }
    const v = this.form.getRawValue();
    this.enviando.set(true);
    // primeiro os arquivos (cada um vira um anexo), depois a avaliação com os ids
    const envios: Observable<number[]> = this.arquivos().length
      ? from(this.arquivos()).pipe(
          concatMap((a) => this.anexos.enviar(a)),
          concatMap((a) => of(a.id)),
          toArray(),
        )
      : of([]);
    envios
      .pipe(
        concatMap((ids) =>
          this.service.avaliar(this.slug(), {
            nota: Number(v.nota),
            titulo: v.titulo.trim(),
            comentario: v.comentario.trim(),
            usoPrincipal: v.usoPrincipal,
            idsAnexos: ids,
          }),
        ),
      )
      .subscribe({
        next: () => {
          this.enviando.set(false);
          this.aviso.set('Avaliação enviada. Ela aparece aqui depois da moderação.');
          this.form.reset({ nota: 5, titulo: '', comentario: '', usoPrincipal: 'Filmagem e viagem' });
          this.arquivos.set([]);
        },
        error: (e: HttpErrorResponse) => {
          this.enviando.set(false);
          const padrao = e.status === 409
            ? 'Você já avaliou este produto.'
            : 'Não foi possível enviar a avaliação.';
          this.avisos.mostrarErro(e, padrao, (mensagem) => this.aviso.set(mensagem));
        },
      });
  }
}
