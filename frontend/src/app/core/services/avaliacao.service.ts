import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { PageResponse } from '../models/page.model';
import { StatusRef } from '../models/status.model';
import { Anexo } from './anexo.service';

export interface Avaliacao {
  id: number;
  nota: number;
  comentario: string | null;
  compraVerificada: boolean;
  status: StatusRef;
  autor: { nome: string };
  produto: { id: number; nome: string; slug: string };
  dataCadastro: string;
  titulo?: string | null;
  usoPrincipal?: string | null;
  /** Rótulo da versão avaliada no grupo (selo "Pro" do protótipo). */
  versao?: string | null;
  anexos?: Anexo[];
}

export interface AvaliacoesProduto {
  media: number | null;
  quantidade: number;
  itens: Avaliacao[];
  /** Com grupo: contagens para "Todas as versões · N" e "Só <versão> · N". */
  quantidadeDoProduto?: number;
  quantidadeDoGrupo?: number;
  /** Quantidade de notas 5, 4, 3, 2 e 1, nessa ordem. */
  distribuicao?: number[];
}

export interface AvaliacaoDTO {
  nota: number;
  comentario: string;
  titulo?: string;
  usoPrincipal?: string;
  idsAnexos?: number[];
}

/** Avaliações com compra verificada e moderação (#39). */
@Injectable({ providedIn: 'root' })
export class AvaliacaoService {
  private readonly http = inject(HttpClient);
  private readonly api = environment.apiUrl;

  /** somenteEsta = só a versão aberta; sem ele, todas as versões do grupo. */
  doProduto(slug: string, somenteEsta = false): Observable<AvaliacoesProduto> {
    const params = somenteEsta ? new HttpParams().set('somenteEsta', true) : undefined;
    return this.http.get<AvaliacoesProduto>(
      `${this.api}/loja/produtos/${encodeURIComponent(slug)}/avaliacoes`,
      { params },
    );
  }

  avaliar(slug: string, dto: AvaliacaoDTO): Observable<Avaliacao> {
    return this.http.post<Avaliacao>(
      `${this.api}/loja/produtos/${encodeURIComponent(slug)}/avaliacoes`,
      dto,
    );
  }

  listarAdmin(idStatus: number | null, page = 0, pageSize = 20): Observable<PageResponse<Avaliacao>> {
    let params = new HttpParams().set('page', page).set('pageSize', pageSize);
    if (idStatus) params = params.set('idStatus', idStatus);
    return this.http.get<PageResponse<Avaliacao>>(`${this.api}/admin/avaliacoes`, { params });
  }

  moderar(id: number, idStatus: number): Observable<void> {
    return this.http.patch<void>(`${this.api}/admin/avaliacoes/${id}`, { idStatus });
  }
}
