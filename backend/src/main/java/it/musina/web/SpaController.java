package it.musina.web;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

@Controller
class SpaController {
    private static final SecureRandom RANDOM = new SecureRandom();

    @GetMapping({"/", "/index.html", "/login", "/connection"})
    @ResponseBody
    ResponseEntity<String> app(HttpServletRequest request) throws java.io.IOException {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String nonce = Base64.getEncoder().encodeToString(bytes);
        request.setAttribute(CspPolicy.NONCE_ATTRIBUTE, nonce);
        String html;
        try (var stream = new ClassPathResource("static/index.html").getInputStream()) {
            html = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        html = html.replace("</head>", "<meta name=\"csp-nonce\" content=\"" + nonce + "\" /></head>");
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
                .body(html);
    }
}
