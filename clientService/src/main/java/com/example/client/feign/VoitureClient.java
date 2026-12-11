package com.example.client.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;
import java.util.Map;

/**
 * Appel au service voiture par NOM LOGIQUE ("service-voiture"), jamais par IP.
 * La resolution passe par Consul : si le conteneur voiture change d'adresse,
 * ce code reste valide.
 */
@FeignClient(name = "service-voiture")
public interface VoitureClient {

    @GetMapping("/api/voitures/byClient/{clientId}")
    List<Map<String, Object>> byClient(@PathVariable("clientId") Long clientId);
}
