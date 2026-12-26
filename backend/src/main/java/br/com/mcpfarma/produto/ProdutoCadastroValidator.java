package br.com.mcpfarma.produto;

public final class ProdutoCadastroValidator {

    private static final int LIMITE_CARACTERES = 200;

    private ProdutoCadastroValidator() {
    }

    public static void validarNomeEApresentacao(String nome, String apresentacao) {
        validarPresenca(nome, apresentacao);

        if (nome.codePointCount(0, nome.length()) > LIMITE_CARACTERES
                || apresentacao.codePointCount(0, apresentacao.length()) > LIMITE_CARACTERES) {
            throw new IllegalArgumentException("Nome e apresentação devem ter até 200 caracteres.");
        }
    }

    public static void validarPresenca(String nome, String apresentacao) {
        if (nome == null || nome.isBlank() || apresentacao == null || apresentacao.isBlank()) {
            throw new IllegalArgumentException("Nome e apresentação são obrigatórios.");
        }
    }
}
