package com.example.voiture.web;

import com.example.voiture.entity.Voiture;
import com.example.voiture.repository.VoitureRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/voitures")
public class VoitureController {

    private final VoitureRepository repository;

    @Value("${spring.application.name:service-voiture}")
    private String instanceName;

    public VoitureController(VoitureRepository repository) {
        this.repository = repository;
    }

    /** Jeu de donnees initial, insere une seule fois dans Micro_VoitureDB. */
    @PostConstruct
    void seed() {
        if (repository.count() == 0) {
            repository.save(new Voiture("Toyota", "Yaris", 1L));
            repository.save(new Voiture("Dacia", "Duster", 1L));
            repository.save(new Voiture("Renault", "Clio", 2L));
            repository.save(new Voiture("Peugeot", "208", 3L));
        }
    }

    @GetMapping
    public List<Voiture> all() {
        return repository.findAll();
    }

    @GetMapping("/byClient/{clientId}")
    public List<Voiture> byClient(@PathVariable Long clientId) {
        return repository.findByClientId(clientId);
    }

    @GetMapping("/info")
    public String info() {
        return "Service Voiture (" + instanceName + ") - " + repository.count() + " voitures en base";
    }
}
