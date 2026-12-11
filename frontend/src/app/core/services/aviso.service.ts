import { HttpErrorResponse } from '@angular/common/http';
import { Injectable, signal } from '@angular/core';
import { ProblemDetail } from '../models/problem.model';

type TipoAviso = 'info' | 'erro';

@Injectable({ providedIn: 'root' })
export class AvisoService {
  readonly mensagem = signal('');
  readonly tipo = signal<TipoAviso>('info');
  readonly visivel = signal(false);
  private timer: ReturnType<typeof setTimeout> | undefined;

  mostrar(texto: string, duracaoMs?: number): void;
  mostrar(texto: string, tipo: TipoAviso): void;
  mostrar(texto: string, tipoOuDuracao: TipoAviso | number = 'info'): void {
    const tipo = typeof tipoOuDuracao === 'number' ? 'info' : tipoOuDuracao;
    const duracaoMs = typeof tipoOuDuracao === 'number' ? tipoOuDuracao : tipo === 'erro' ? 5000 : 1800;
    clearTimeout(this.timer);
    this.tipo.set(tipo);
    this.mensagem.set(texto);
    this.visivel.set(true);
    this.timer = setTimeout(() => this.visivel.set(false), duracaoMs);
  }

  mostrarErro(
    resposta: unknown,
    padrao: string,
    mostrarCampo?: (mensagem: string, campo: string) => void,
  ): void {
    if (resposta instanceof HttpErrorResponse && resposta.status === 0) {
      this.mostrar('Sem conexão com o servidor. Tente de novo em instantes.', 'erro');
      return;
    }
    const problema = resposta instanceof HttpErrorResponse ? (resposta.error as ProblemDetail | null) : null;
    const campo = problema?.errors?.find((erro) => erro.field);
    if (campo && mostrarCampo) {
      mostrarCampo(campo.message, campo.field);
      return;
    }
    this.mostrar(campo?.message ?? problema?.detail ?? padrao, 'erro');
  }
}
