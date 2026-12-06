package br.com.droneshop.catalogo.service;

import java.math.BigDecimal;
import java.util.List;

import br.com.droneshop.catalogo.dto.CategoriaLojaDTO;
import br.com.droneshop.catalogo.dto.FiltrosLojaDTO;
import br.com.droneshop.catalogo.dto.MarcaLojaDTO;
import br.com.droneshop.catalogo.dto.ProdutoLojaDetalheDTO;
import br.com.droneshop.catalogo.dto.ProdutoLojaItemDTO;
import br.com.droneshop.dto.PageResponse;

/** Rotas públicas da vitrine (#21). Só ATIVO aparece (RN17). */
public interface LojaService {

    List<CategoriaLojaDTO> listarCategorias(String tipo);

    List<MarcaLojaDTO> listarMarcas(Boolean destaque);

    PageResponse<ProdutoLojaItemDTO> listarProdutos(Filtro filtro, String ordem, int page, int pageSize);

    /** Marcas com quantidade e faixa de preço; o tipo (DRONE, ACESSORIO) é opcional. */
    FiltrosLojaDTO buscarFiltros(String categoria, String tipo);

    ProdutoLojaDetalheDTO buscarProduto(String slug);

    /**
     * alcance, autonomia, anac e disponibilidade recebem a chave da faixa do filtro do protótipo
     * (ex.: alcance=5-10, autonomia=35+, anac=livre|sisant, disponibilidade=pronta|prevenda);
     * compativel é o slug do drone ou do grupo de drones.
     */
    record Filtro(String categoria, String subcategoria, String marca, String tipo, BigDecimal precoMin,
            BigDecimal precoMax, Integer autonomiaMin, Integer alcanceMin, String nome, String busca,
            String alcance, String autonomia, String anac, String compativel, String disponibilidade) {

        public Filtro(String categoria, String subcategoria, String marca, String tipo, BigDecimal precoMin,
                BigDecimal precoMax, Integer autonomiaMin, Integer alcanceMin, String nome, String busca) {
            this(categoria, subcategoria, marca, tipo, precoMin, precoMax, autonomiaMin, alcanceMin, nome, busca,
                    null, null, null, null, null);
        }
    }

    /** Busca da barra do storefront (#43): nome, SKU, marca e tags; grava o termo normalizado. */
    PageResponse<ProdutoLojaItemDTO> buscar(String q, int page, int pageSize);

    /**
     * "Quem levou este drone também comprou" (protótipo, carrinho.html): os produtos que mais
     * aparecem nos mesmos pedidos que os informados; sem histórico, os acessórios compatíveis.
     */
    List<ProdutoLojaItemDTO> recomendacoes(List<Long> idsProdutos, int limite);
}
