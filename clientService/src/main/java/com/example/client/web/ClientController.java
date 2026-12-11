package com.example.client.web;

import com.example.client.entity.Client;
import com.example.client.feign.VoitureClient;
import com.example.client.repository.ClientRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/clients")
public class ClientController {

    private final ClientRepository repository;
    private final VoitureClient voitureClient;

    @Value("${spring.application.name:service-client}")
    private String instanceName;

    public ClientController(ClientRepository repository, VoitureClient voitureClient) {
        this.repository = repository;
        this.voitureClient = voitureClient;
    }

    @PostConstruct
    void seed() {
        if (repository.count() == 0) {
            repository.save(new Client("Ahmed", "ahmed@example.com"));
            repository.save(new Client("Sara", "sara@example.com"));
            repository.save(new Client("Youssef", "youssef@example.com"));
        }
    }

    @GetMapping
    public List<Client> all() {
        return repository.findAll();
    }

    @GetMapping("/info")
    public String info() {
        return "Service Client (" + instanceName + ") - " + repository.count() + " clients en base";
    }

    /** Appel synchrone au service voiture via Consul (nom logique). */
    @GetMapping("/{id}/voitures")
    public Map<String, Object> voituresDuClient(@PathVariable Long id) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("service", instanceName);
        body.put("clientId", id);
        body.put("voitures", voitureClient.byClient(id));
        return body;
    }
}
