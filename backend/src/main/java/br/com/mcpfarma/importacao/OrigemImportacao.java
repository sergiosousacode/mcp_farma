package br.com.mcpfarma.importacao;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Enumeration;

@Component
class OrigemImportacao {

    private final URI origemPublica;

    OrigemImportacao(@Value("${MCP_FARMA_IMPORTACAO_ORIGEM:}") String origemConfigurada) {
        origemPublica = origemConfigurada.isEmpty() ? null : lerOrigem(origemConfigurada);
        if (!origemConfigurada.isEmpty() && origemPublica == null) {
            throw new IllegalArgumentException("MCP_FARMA_IMPORTACAO_ORIGEM deve ser uma origem HTTP ou HTTPS válida.");
        }
    }

    boolean permitida(HttpServletRequest requisicao) {
        Enumeration<String> sinais = requisicao.getHeaders("Sec-Fetch-Site");
        if (sinais.hasMoreElements()) {
            String sinal = sinais.nextElement();
            if (sinais.hasMoreElements() || (!"same-origin".equals(sinal) && !"none".equals(sinal))) {
                return false;
            }
        }

        Enumeration<String> origens = requisicao.getHeaders("Origin");
        if (!origens.hasMoreElements()) {
            return true;
        }

        URI origem = lerOrigem(origens.nextElement());
        if (origens.hasMoreElements() || origem == null) {
            return false;
        }

        String esquema = origemPublica == null ? requisicao.getScheme() : origemPublica.getScheme();
        String host = origemPublica == null ? requisicao.getServerName() : origemPublica.getHost();
        int porta = origemPublica == null ? requisicao.getServerPort() : portaEfetiva(origemPublica);

        return origem.getScheme().equalsIgnoreCase(esquema)
                && origem.getHost().equalsIgnoreCase(host)
                && portaEfetiva(origem) == porta;
    }

    private static URI lerOrigem(String valor) {
        try {
            URI origem = URI.create(valor);
            if (("http".equalsIgnoreCase(origem.getScheme()) || "https".equalsIgnoreCase(origem.getScheme()))
                    && origem.getHost() != null && origem.getRawUserInfo() == null
                    && origem.getRawPath().isEmpty() && origem.getRawQuery() == null
                    && origem.getRawFragment() == null
                    && !origem.getRawAuthority().endsWith(":")
                    && origem.getPort() != 0 && origem.getPort() <= 65535) {
                return origem;
            }
        } catch (IllegalArgumentException invalida) {
            return null;
        }
        return null;
    }

    private static int portaEfetiva(URI origem) {
        if (origem.getPort() != -1) {
            return origem.getPort();
        }
        return "https".equalsIgnoreCase(origem.getScheme()) ? 443 : 80;
    }
}
