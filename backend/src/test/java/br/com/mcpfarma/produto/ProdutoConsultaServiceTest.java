
package br.com.mcpfarma.produto;

import br.com.mcpfarma.produto.dto.ProdutoDivulgavelDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProdutoConsultaServiceTest {

    @Mock
    private ProdutoRepository repository;

    private ProdutoConsultaService service;

    @BeforeEach
    void configurar() {
        service = new ProdutoConsultaService(repository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void deveRetornarListaVaziaSemConsultarBancoQuandoNomeForInvalido(String nome) {
        assertTrue(service.buscarPublicaveisPorNome(nome).isEmpty());
        verifyNoInteractions(repository);
    }

    @Test
    void deveProjetarProdutoAtivoEPublicavelPorEan() {
        String ean = "7891234567895";
        Produto produto = new Produto("codigo-interno", ean, "Produto Teste", "Caixa");
        ReflectionTestUtils.setField(produto, "id", 1L);
        ReflectionTestUtils.setField(produto, "publicavel", true);
        when(repository.findByEan(ean)).thenReturn(Optional.of(produto));

        assertEquals(Optional.of(new ProdutoDivulgavelDTO(ean, "Produto Teste", "Caixa")),
                service.buscarPublicavelPorEan(ean));
    }

    @Test
    void deveRetornarVazioParaDivulgacaoQuandoEanNaoExiste() {
        String ean = "7891234567895";
        when(repository.findByEan(ean)).thenReturn(Optional.empty());

        assertTrue(service.buscarPublicavelPorEan(ean).isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"false, true", "true, false"})
    void deveExcluirProdutoInativoOuNaoPublicavelDaDivulgacao(boolean ativo, boolean publicavel) {
        String ean = "7891234567895";
        Produto produto = new Produto(null, ean, "Produto Teste", "Caixa");
        ReflectionTestUtils.setField(produto, "ativo", ativo);
        ReflectionTestUtils.setField(produto, "publicavel", publicavel);
        when(repository.findByEan(ean)).thenReturn(Optional.of(produto));

        assertTrue(service.buscarPublicavelPorEan(ean).isEmpty());
    }

    @Test
    void deveRetornarVazioQuandoProdutoNaoExiste() {
        String ean = "7891234567890";

        when(repository.findByEan(ean))
                .thenReturn(Optional.empty());

        var resultado = service.buscarPorEan(ean);

        assertTrue(resultado.isEmpty());
        verify(repository).findByEan(ean);
    }


@Test
void deveRetornarProdutoAtivoPorEan() {

    String ean = "7891234567895";

    Produto produto = new Produto(
            null,
            ean,
            "Dipirona 500mg",
            "10 comprimidos"
    );

    when(repository.findByEan(ean))
            .thenReturn(Optional.of(produto));

    var resultado = service.buscarPorEan(ean);

    assertTrue(resultado.isPresent());
    assertEquals(ean, resultado.get().ean());
    assertEquals("Dipirona 500mg", resultado.get().nome());
    assertEquals("10 comprimidos", resultado.get().apresentacao());

    verify(repository).findByEan(ean);
}


@Test
void naoDeveRetornarProdutoInativo() {

    String ean = "7891234567895";

    Produto produto = new Produto(
            null,
            ean,
            "Produto Inativo",
            "10 comprimidos"
    );

    ReflectionTestUtils.setField(produto, "ativo", false);

    when(repository.findByEan(ean))
            .thenReturn(Optional.of(produto));

    var resultado = service.buscarPorEan(ean);

    assertTrue(resultado.isEmpty());

    verify(repository).findByEan(ean);
}


}
