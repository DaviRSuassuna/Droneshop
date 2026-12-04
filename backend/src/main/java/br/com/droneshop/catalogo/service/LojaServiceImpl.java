package br.com.droneshop.catalogo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import br.com.droneshop.catalogo.dto.CategoriaLojaDTO;
import br.com.droneshop.catalogo.dto.FiltrosLojaDTO;
import br.com.droneshop.catalogo.dto.MarcaLojaDTO;
import br.com.droneshop.catalogo.dto.ProdutoLojaDetalheDTO;
import br.com.droneshop.catalogo.dto.ProdutoLojaItemDTO;
import br.com.droneshop.catalogo.mapper.MidiaProdutoResponseMapper;
import br.com.droneshop.catalogo.model.Acessorio;
import br.com.droneshop.catalogo.model.Categoria;
import br.com.droneshop.catalogo.model.Drone;
import br.com.droneshop.catalogo.model.Marca;
import br.com.droneshop.catalogo.model.Produto;
import br.com.droneshop.catalogo.model.Promocao;
import br.com.droneshop.catalogo.model.EscopoPromocao;
import br.com.droneshop.catalogo.model.StatusCategoria;
import br.com.droneshop.catalogo.model.StatusMarca;
import br.com.droneshop.catalogo.model.StatusProduto;
import br.com.droneshop.catalogo.model.Subcategoria;
import br.com.droneshop.catalogo.model.TipoProduto;
import br.com.droneshop.catalogo.repository.CategoriaRepository;
import br.com.droneshop.catalogo.repository.MarcaRepository;
import br.com.droneshop.catalogo.repository.MidiaProdutoRepository;
import br.com.droneshop.catalogo.repository.ProdutoRepository;
import br.com.droneshop.catalogo.repository.PromocaoRepository;
import br.com.droneshop.catalogo.repository.SubcategoriaRepository;
import br.com.droneshop.catalogo.repository.TermoBuscadoRepository;
import br.com.droneshop.exception.ValidationException;
import br.com.droneshop.dto.PageResponse;
import br.com.droneshop.exception.ResourceNotFoundException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class LojaServiceImpl implements LojaService {

    @Inject
    TermoBuscadoRepository termos;

    @Inject
    CategoriaRepository categoriaRepository;

    @Inject
    SubcategoriaRepository subcategoriaRepository;

    @Inject
    MarcaRepository marcaRepository;

    @Inject
    ProdutoRepository produtoRepository;

    @Inject
    MidiaProdutoRepository midiaRepository;

    @Inject
    PromocaoRepository promocaoRepository;

    @Inject
    VendasRecentes vendasRecentes;

    /** Item da vitrine: a versão que representa o grupo (a mais barata) e o que vale para o grupo todo. */
    private record Item(Produto representante, BigDecimal precoMinimo, boolean disponivel) {
    }

    @Override
    @Transactional
    public List<CategoriaLojaDTO> listarCategorias(String tipo) {
        List<Categoria> categorias = vazio(tipo) == null
                ? categoriaRepository.list("status = ?1 and exibirMenu = true order by ordemExibicao, nome",
                        StatusCategoria.ATIVA)
                : categoriaRepository.list(
                        "status = ?1 and exibirMenu = true and tipo = ?2 order by ordemExibicao, nome",
                        StatusCategoria.ATIVA, tipo(tipo));
        return categorias.stream()
                .map(c -> new CategoriaLojaDTO(c.getId(), c.getNome(), c.getSlug(), c.getTipo(),
                        subcategoriaRepository.findByCategoria(c.getId()).list().stream()
                                .filter(s -> s.getStatus() == StatusCategoria.ATIVA)
                                .map(s -> new CategoriaLojaDTO.Subcategoria(s.getId(), s.getNome(), s.getSlug()))
                                .toList()))
                .toList();
    }

    @Override
    @Transactional
    public List<MarcaLojaDTO> listarMarcas(Boolean destaque) {
        List<Marca> marcas = Boolean.TRUE.equals(destaque)
                ? marcaRepository.list("status = ?1 and destacarHome = true order by nome", StatusMarca.ATIVA)
                : marcaRepository.list("status = ?1 order by nome", StatusMarca.ATIVA);
        return marcas.stream().map(m -> new MarcaLojaDTO(m.getId(), m.getNome(), m.getSlug(), m.getLogoUrl()))
                .toList();
    }

    @Override
    @Transactional
    public PageResponse<ProdutoLojaItemDTO> listarProdutos(Filtro filtro, String ordem, int page, int pageSize) {
        List<Item> itens = itens(filtro).stream()
                .filter(i -> filtro.precoMin() == null
                        || (i.precoMinimo() != null && i.precoMinimo().compareTo(filtro.precoMin()) >= 0))
                .filter(i -> filtro.precoMax() == null
                        || (i.precoMinimo() != null && i.precoMinimo().compareTo(filtro.precoMax()) <= 0))
                .filter(i -> vazio(filtro.disponibilidade()) == null
                        || i.disponivel() == "pronta".equals(filtro.disponibilidade().trim()))
                .toList();
        VendasRecentes.Retrato vendas = vendasRecentes.consultar();
        itens = itens.stream().sorted(ordenacao(ordem, vendas)).toList();
        int tamanho = pageSize <= 0 ? 10 : pageSize;
        int pagina = Math.max(page, 0);
        int inicio = Math.min(pagina * tamanho, itens.size());
        List<Item> trecho = itens.subList(inicio, Math.min(inicio + tamanho, itens.size()));
        return PageResponse.of(trecho, pagina, tamanho, itens.size(), i -> paraItem(i, vendas));
    }

    @Override
    @Transactional
    public FiltrosLojaDTO buscarFiltros(String categoria, String tipo) {
        List<Item> itens = itens(new Filtro(categoria, null, null, tipo, null, null, null, null, null, null));
        Map<String, FiltrosLojaDTO.Marca> marcas = new LinkedHashMap<>();
        itens.stream()
                .map(i -> i.representante().getMarca())
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(Marca::getNome, String.CASE_INSENSITIVE_ORDER))
                .forEach(m -> marcas.merge(m.getSlug(), new FiltrosLojaDTO.Marca(m.getSlug(), m.getNome(), 1),
                        (a, b) -> new FiltrosLojaDTO.Marca(a.slug(), a.nome(), a.quantidade() + 1)));
        List<BigDecimal> precos = itens.stream().map(Item::precoMinimo).filter(Objects::nonNull).toList();
        FiltrosLojaDTO.Preco preco = new FiltrosLojaDTO.Preco(
                precos.stream().min(Comparator.naturalOrder()).orElse(null),
                precos.stream().max(Comparator.naturalOrder()).orElse(null));
        List<Produto> todos = itens.stream().flatMap(i -> versoes(i.representante()).stream()).toList();
        Map<String, FiltrosLojaDTO.Opcao> subcategorias = new LinkedHashMap<>();
        itens.stream().map(i -> i.representante().getSubcategoria()).filter(Objects::nonNull)
                .sorted(Comparator.comparing(Subcategoria::getOrdemExibicao, Comparator.nullsLast(Integer::compare))
                        .thenComparing(Subcategoria::getNome))
                .forEach(s -> subcategorias.merge(s.getSlug(), new FiltrosLojaDTO.Opcao(s.getSlug(), s.getNome(), 1),
                        (a, b) -> new FiltrosLojaDTO.Opcao(a.valor(), a.nome(), a.quantidade() + 1)));
        Map<String, FiltrosLojaDTO.Opcao> compativeis = new LinkedHashMap<>();
        todos.stream().filter(Acessorio.class::isInstance).map(Acessorio.class::cast)
                .flatMap(a -> a.getCompativeis().stream()
                        .filter(c -> c instanceof Drone && c.getStatus() == StatusProduto.ATIVO)
                        .map(c -> c.getGrupo() != null ? List.of(c.getGrupo().getSlug(), c.getGrupo().getNome())
                                : List.of(c.getSlug(), c.getNome()))
                        .distinct())
                .forEach(c -> compativeis.merge(c.get(0), new FiltrosLojaDTO.Opcao(c.get(0), c.get(1), 1),
                        (a, b) -> new FiltrosLojaDTO.Opcao(a.valor(), a.nome(), a.quantidade() + 1)));
        return new FiltrosLojaDTO(new ArrayList<>(marcas.values()), preco, new ArrayList<>(subcategorias.values()),
                contar(Vitrine.ALCANCES, itens, Vitrine::faixaAlcance),
                contar(Vitrine.AUTONOMIAS, itens, Vitrine::faixaAutonomia),
                contar(Vitrine.ANAC, itens, Vitrine::anac),
                compativeis.values().stream()
                        .sorted(Comparator.comparingLong(FiltrosLojaDTO.Opcao::quantidade).reversed()).toList(),
                Vitrine.DISPONIBILIDADE.stream().map(f -> new FiltrosLojaDTO.Opcao(f.valor(), f.nome(),
                        itens.stream().filter(i -> i.disponivel() == "pronta".equals(f.valor())).count())).toList());
    }

    @Override
    @Transactional
    public List<ProdutoLojaItemDTO> recomendacoes(List<Long> idsProdutos, int limite) {
        if (idsProdutos.isEmpty())
            return List.of();
        List<Produto> base = produtoRepository.list("id in ?1", idsProdutos);
        java.util.Set<Long> fora = new java.util.HashSet<>(idsProdutos);
        java.util.LinkedHashSet<Produto> escolhidos = new java.util.LinkedHashSet<>();
        // 1. comprados juntos: produtos dos mesmos pedidos (não cancelados), dos mais frequentes aos menos
        produtoRepository.getEntityManager().createQuery("select o.produto, count(distinct o.pedido) from ItemPedido o"
                + " where o.pedido.status <> br.com.droneshop.pedido.model.StatusPedido.CANCELADO"
                + " and o.produto.id not in :ids and o.pedido in (select i.pedido from ItemPedido i where i.produto.id in :ids)"
                + " group by o.produto order by count(distinct o.pedido) desc", Object[].class)
                .setParameter("ids", idsProdutos).setMaxResults(limite * 3).getResultList().stream()
                .map(l -> (Produto) l[0]).forEach(escolhidos::add);
        // 2. sem histórico suficiente: acessórios compatíveis com os produtos do carrinho
        for (Produto p : base)
            acessoriosCompativeisCom(p).forEach(escolhidos::add);
        // 3. completa com os acessórios mais vendidos e, por fim, os em destaque
        VendasRecentes.Retrato vendas = vendasRecentes.consultar();
        if (escolhidos.size() < limite + fora.size())
            produtoRepository.getEntityManager().createQuery("select a from Acessorio a where a.status = :s",
                    Produto.class).setParameter("s", StatusProduto.ATIVO).getResultList().stream()
                    .sorted(Comparator.<Produto>comparingLong(a -> vendas.de(a.getId())).reversed()
                            .thenComparing(Produto::isDestaque, Comparator.reverseOrder())
                            .thenComparing(Produto::getNome))
                    .forEach(escolhidos::add);
        return escolhidos.stream()
                .filter(p -> p.getStatus() == StatusProduto.ATIVO && !fora.contains(p.getId()) && p.getPreco() != null)
                .limit(limite)
                .map(p -> paraItem(item(List.of(p)), vendas))
                .toList();
    }

    private List<Produto> acessoriosCompativeisCom(Produto p) {
        return produtoRepository.getEntityManager().createQuery("select a from Acessorio a join a.compativeis c"
                + " where c.id = :id or (c.grupo is not null and c.grupo = :grupo)", Produto.class)
                .setParameter("id", p.getId()).setParameter("grupo", p.getGrupo()).getResultList();
    }

    /** Conta os itens (um por grupo) que têm alguma versão em cada faixa; faixa vazia some do filtro. */
    private List<FiltrosLojaDTO.Opcao> contar(List<Vitrine.Faixa> faixas, List<Item> itens,
            java.util.function.Function<Produto, String> faixaDe) {
        return faixas.stream()
                .map(f -> new FiltrosLojaDTO.Opcao(f.valor(), f.nome(), itens.stream()
                        .filter(i -> versoes(i.representante()).stream().anyMatch(v -> f.valor().equals(faixaDe.apply(v))))
                        .count()))
                .filter(o -> o.quantidade() > 0)
                .toList();
    }

    /** Versões ativas do grupo do produto, ou só ele. */
    private static List<Produto> versoes(Produto p) {
        return p.getGrupo() == null ? List.of(p)
                : p.getGrupo().getProdutos().stream().filter(v -> v.getStatus() == StatusProduto.ATIVO).toList();
    }

    @Override
    @Transactional
    public ProdutoLojaDetalheDTO buscarProduto(String slug) {
        Produto p = produtoRepository.find("slug = ?1 and status = ?2", slug, StatusProduto.ATIVO).firstResult();
        if (p == null)
            throw new ResourceNotFoundException("Produto não encontrado.");

        Drone d = p instanceof Drone drone ? drone : null;
        Acessorio a = p instanceof Acessorio acessorio ? acessorio : null;
        ProdutoLojaDetalheDTO.Grupo grupo = null;
        if (p.getGrupo() != null) {
            grupo = new ProdutoLojaDetalheDTO.Grupo(p.getGrupo().getNome(), p.getGrupo().getSlug(),
                    p.getGrupo().getProdutos().stream()
                            .filter(v -> v.getStatus() == StatusProduto.ATIVO)
                            .sorted(Comparator.comparingInt(Produto::getOrdemNoGrupo).thenComparing(Produto::getId))
                            .map(v -> new ProdutoLojaDetalheDTO.Versao(v.getId(), v.getRotuloNoGrupo(), v.getSlug(),
                                    v.getPreco(), KitCalculo.disponivel(v)))
                            .toList());
        }
        return new ProdutoLojaDetalheDTO(
                p.getId(), p.getNome(), p.getSlug(), p.getTipo(), p.getDescricaoCurta(), p.getDescricao(),
                referencia(p.getMarca()), referencia(p.getSubcategoria()), p.getGarantiaMeses(),
                p.getMetaTitle(), p.getMetaDescription(),
                d == null ? null : d.getPesoGramas(),
                d == null ? null : d.getDimensoesDobrado(),
                d == null ? null : d.getDimensoesAberto(),
                d == null ? null : d.getAutonomiaMinutos(),
                d == null ? null : d.getAlcanceMetros(),
                d == null ? null : d.getVelocidadeMaximaKmh(),
                d == null ? null : d.getResolucaoFotoMp(),
                d == null ? null : d.getTipoSensor(),
                d == null ? null : d.getResolucaoVideo(),
                d == null ? null : d.getEstabilizacao(),
                d == null ? null : d.getTipoBateria(),
                d == null ? null : d.getCapacidadeBateriaMah(),
                d == null ? null : d.getTempoCarregamentoMinutos(),
                d == null ? null : d.isGpsIntegrado(),
                d == null ? null : d.isSensoresAnticolisao(),
                d == null ? null : d.isExigeRegistroAnac(),
                d == null ? null : d.getClasseAnac(),
                a == null ? null : a.getTipoAcessorio(),
                a == null ? null : a.getPesoItemG(),
                p.getSku(), p.getPreco(), KitCalculo.disponivel(p), p.getImagemPrincipal(), grupo,
                MidiaProdutoResponseMapper.toResponse(midiaRepository.findByProdutoId(p.getId())));
    }

    private ProdutoLojaDetalheDTO.Referencia referencia(Marca m) {
        return m == null ? null : new ProdutoLojaDetalheDTO.Referencia(m.getId(), m.getNome(), m.getSlug());
    }

    private ProdutoLojaDetalheDTO.Referencia referencia(Subcategoria s) {
        return s == null ? null : new ProdutoLojaDetalheDTO.Referencia(s.getId(), s.getNome(), s.getSlug());
    }

    /** Produtos ATIVO que passam nos filtros, juntados por grupo (D40). O preço é filtrado depois. */
    private List<Item> itens(Filtro f) {
        StringBuilder hql = new StringBuilder("select p from Produto p left join p.marca m left join p.subcategoria s"
                + " left join s.categoria c where p.status = :status");
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("status", StatusProduto.ATIVO);
        if (vazio(f.categoria()) != null) {
            hql.append(" and c.slug = :categoria");
            params.put("categoria", f.categoria().trim());
        }
        if (vazio(f.subcategoria()) != null) {
            hql.append(" and s.slug = :subcategoria");
            params.put("subcategoria", f.subcategoria().trim());
        }
        if (vazio(f.marca()) != null) {
            hql.append(" and m.slug = :marca");
            params.put("marca", f.marca().trim());
        }
        List<Produto> produtos = produtoRepository.find(hql.toString(), params).list();

        TipoProduto tipo = vazio(f.tipo()) == null ? null : tipo(f.tipo());
        String nome = normalizar(f.nome());
        String[] palavras = vazio(f.busca()) == null ? null : termo(f.busca()).split(" ");
        Map<String, List<Produto>> grupos = new LinkedHashMap<>();
        for (Produto p : produtos) {
            if (vazio(f.tipo()) != null && p.getTipo() != tipo)
                continue;
            if (nome != null && !normalizar(p.getNome()).contains(nome))
                continue;
            if (palavras != null && !contemTodas(p, palavras))
                continue;
            if (f.autonomiaMin() != null && !(p instanceof Drone d && d.getAutonomiaMinutos() != null
                    && d.getAutonomiaMinutos() >= f.autonomiaMin()))
                continue;
            if (f.alcanceMin() != null && !(p instanceof Drone d && d.getAlcanceMetros() != null
                    && d.getAlcanceMetros() >= f.alcanceMin()))
                continue;
            if (vazio(f.alcance()) != null && !f.alcance().trim().equals(Vitrine.faixaAlcance(p)))
                continue;
            if (vazio(f.autonomia()) != null && !f.autonomia().trim().equals(Vitrine.faixaAutonomia(p)))
                continue;
            if (vazio(f.anac()) != null && !f.anac().trim().equals(Vitrine.anac(p)))
                continue;
            if (vazio(f.compativel()) != null && !Vitrine.compativelCom(p, f.compativel().trim()))
                continue;
            String chave = p.getGrupo() != null ? "g" + p.getGrupo().getId() : "p" + p.getId();
            grupos.computeIfAbsent(chave, k -> new ArrayList<>()).add(p);
        }
        return grupos.values().stream().map(this::item).toList();
    }

    private Item item(List<Produto> versoes) {
        Produto representante = versoes.stream()
                .min(Comparator.comparing(Produto::getPreco, Comparator.nullsLast(Comparator.<BigDecimal>naturalOrder()))
                        .thenComparing(Produto::getId))
                .orElseThrow();
        boolean disponivel = versoes.stream().anyMatch(v -> KitCalculo.disponivel(v) > 0);
        return new Item(representante, representante.getPreco(), disponivel);
    }

    private ProdutoLojaItemDTO paraItem(Item i, VendasRecentes.Retrato vendas) {
        Produto p = i.representante();
        String nome = p.getGrupo() != null && p.getGrupo().getNome() != null ? p.getGrupo().getNome() : p.getNome();
        List<Produto> versoes = p.getGrupo() == null ? List.of(p)
                : p.getGrupo().getProdutos().stream()
                        .filter(v -> v.getStatus() == StatusProduto.ATIVO)
                        .sorted(Comparator.comparingInt(Produto::getOrdemNoGrupo))
                        .toList();
        List<String> rotulos = p.getGrupo() == null ? List.of()
                : versoes.stream().map(Produto::getRotuloNoGrupo).filter(Objects::nonNull).toList();
        BigDecimal preco = i.precoMinimo();
        BigDecimal precoDe = null;
        Promocao promocao = promocaoVigente(p);
        if (promocao != null && preco != null) {
            precoDe = preco;
            preco = comDesconto(preco, promocao);
        }
        return new ProdutoLojaItemDTO(p.getId(), nome, p.getSlug(), p.getTipo(),
                p.getMarca() == null ? null : new ProdutoLojaItemDTO.Marca(p.getMarca().getNome()),
                preco, p.getImagemPrincipal(), i.disponivel(), rotulos, resumo(p, versoes), precoDe,
                selo(versoes, vendas, promocao));
    }

    /**
     * Prioridade: OFERTA (promoção vigente com o selo ligado), MAIS VENDIDO, NOVO, depois o selo
     * técnico das tags (RTK, FPV, AGRO).
     */
    private static String selo(List<Produto> versoes, VendasRecentes.Retrato vendas, Promocao promocao) {
        if (promocao != null && promocao.isSeloOferta())
            return "OFERTA";
        if (versoes.stream().anyMatch(v -> vendas.campeoes().contains(v.getId())))
            return "MAIS VENDIDO";
        LocalDate hoje = LocalDate.now();
        if (versoes.stream().anyMatch(v -> Vitrine.novo(v, hoje)))
            return "NOVO";
        return versoes.stream().map(Vitrine::seloTecnico).filter(Objects::nonNull).findFirst().orElse(null);
    }

    private Promocao promocaoVigente(Produto p) {
        return promocaoRepository.vigentes(LocalDateTime.now()).stream()
                .filter(pr -> pr.getEscopo() == EscopoPromocao.PRODUTO)
                .filter(pr -> pr.getProdutos().stream().anyMatch(x -> x.getId().equals(p.getId())))
                .findFirst().orElse(null);
    }

    private static BigDecimal comDesconto(BigDecimal preco, Promocao promocao) {
        BigDecimal desconto = promocao.getPercentualDesconto() != null
                ? preco.multiply(promocao.getPercentualDesconto()).movePointLeft(2)
                : promocao.getValorDesconto();
        return preco.subtract(desconto == null ? BigDecimal.ZERO : desconto).max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
    }

    /** Linha do card como no protótipo: "até 43 min · até 15 km · 4K" no grupo, sem "até" no avulso. */
    static String resumo(Produto p, List<Produto> versoes) {
        if (!(p instanceof Drone))
            return p.getDescricaoCurta();
        List<Drone> drones = versoes.stream().filter(Drone.class::isInstance).map(Drone.class::cast).toList();
        if (drones.isEmpty())
            return null;
        String ate = drones.size() > 1 ? "até " : "";
        List<String> partes = new ArrayList<>();
        Drone d = (Drone) p;
        if (drones.size() == 1 && d.getPesoGramas() != null && d.getPesoGramas() < 250)
            partes.add(d.getPesoGramas() + " g");
        drones.stream().map(Drone::getAutonomiaMinutos).filter(Objects::nonNull).max(Integer::compare)
                .ifPresent(m -> partes.add(ate + m + " min"));
        drones.stream().map(Drone::getAlcanceMetros).filter(Objects::nonNull).max(Integer::compare)
                .ifPresent(m -> partes.add(ate + (m >= 1000 ? (m / 1000) + " km" : m + " m")));
        String video = drones.get(0).getResolucaoVideo();
        if (video != null)
            partes.add(video);
        return partes.isEmpty() ? null : String.join(" · ", partes);
    }

    private Comparator<Item> ordenacao(String ordem, VendasRecentes.Retrato vendas) {
        Comparator<Item> porNome = Comparator.comparing(i -> normalizar(i.representante().getNome()),
                Comparator.nullsLast(Comparator.<String>naturalOrder()));
        Comparator<Item> porPreco = Comparator.comparing(Item::precoMinimo,
                Comparator.nullsLast(Comparator.<BigDecimal>naturalOrder()));
        String o = vazio(ordem) == null ? "nome" : ordem.trim();
        return switch (o) {
            case "preco" -> porPreco.thenComparing(porNome);
            case "-preco" -> porPreco.reversed().thenComparing(porNome);
            case "vendidos" -> Comparator.<Item>comparingLong(i -> versoes(i.representante()).stream()
                    .mapToLong(v -> vendas.de(v.getId())).sum()).reversed().thenComparing(porNome);
            case "-autonomia" -> Comparator.<Item, Integer>comparing(i -> versoes(i.representante()).stream()
                    .filter(Drone.class::isInstance).map(v -> ((Drone) v).getAutonomiaMinutos())
                    .filter(Objects::nonNull).max(Integer::compare).orElse(null),
                    Comparator.nullsLast(Comparator.<Integer>reverseOrder())).thenComparing(porNome);
            case "lancamento" -> porLancamento(porNome);
            // capa da loja: o que está em promoção com "Destacar no banner da home" vem primeiro
            case "home" -> {
                java.util.Set<Long> naCapa = idsNaCapa();
                yield Comparator.<Item>comparingInt(i -> versoes(i.representante()).stream()
                        .anyMatch(v -> naCapa.contains(v.getId())) ? 0 : 1)
                        .thenComparing(porLancamento(porNome));
            }
            default -> porNome;
        };
    }

    private static Comparator<Item> porLancamento(Comparator<Item> porNome) {
        return Comparator.<Item, LocalDate>comparing(i -> i.representante().getDataLancamento(),
                Comparator.nullsLast(Comparator.<LocalDate>reverseOrder())).thenComparing(porNome);
    }

    private java.util.Set<Long> idsNaCapa() {
        java.util.Set<Long> ids = new java.util.HashSet<>();
        for (Promocao pr : promocaoRepository.vigentes(LocalDateTime.now()))
            if (pr.isDestaqueHome() && pr.getEscopo() == EscopoPromocao.PRODUTO)
                pr.getProdutos().forEach(x -> ids.add(x.getId()));
        return ids;
    }

    /** Tipo pelo nome (DRONE, ACESSORIO, KIT); nome desconhecido não casa com nenhum produto. */
    private TipoProduto tipo(String tipo) {
        for (TipoProduto t : TipoProduto.values())
            if (t.getNome().equalsIgnoreCase(tipo.trim()))
                return t;
        return null;
    }

    @Override
    @Transactional
    public PageResponse<ProdutoLojaItemDTO> buscar(String q, int page, int pageSize) {
        if (q == null || termo(q).length() < 2)
            throw ValidationException.of("q", "Digite ao menos 2 caracteres para buscar (back)");
        PageResponse<ProdutoLojaItemDTO> r = listarProdutos(
                new Filtro(null, null, null, null, null, null, null, null, null, q), null, page, pageSize);
        termos.registrar(termo(q), (int) r.totalItems());
        return r;
    }

    /** Termo normalizado: minúsculo, sem acento e com os espaços colapsados (D23). */
    public static String termo(String q) {
        String n = normalizar(q);
        return n == null ? "" : n.replaceAll("\s+", " ");
    }

    private static boolean contemTodas(Produto p, String[] palavras) {
        String texto = normalizar(String.join(" ", p.getNome() == null ? "" : p.getNome(),
                p.getSku() == null ? "" : p.getSku(),
                p.getMarca() == null ? "" : p.getMarca().getNome(),
                p.getTags() == null ? "" : p.getTags()));
        if (texto == null)
            return false;
        for (String w : palavras)
            if (!texto.contains(w))
                return false;
        return true;
    }

    private static String vazio(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static String normalizar(String s) {
        if (vazio(s) == null)
            return null;
        return Normalizer.normalize(s.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }
}
