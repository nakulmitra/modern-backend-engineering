package com.tutorial.config;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

@Component
public class ExternalConfigLoader {

	private static final Logger log = LoggerFactory.getLogger(ExternalConfigLoader.class);

	@Value("${load-balancer.config-file}")
	private String configFilePath;

	private final RuntimeConfigManager configManager;

	public ExternalConfigLoader(RuntimeConfigManager configManager) {
		super();
		this.configManager = configManager;
	}

	@PostConstruct
	public void loadInitialConfig() {
		loadConfig();
	}

	@Scheduled(fixedDelay = 5000)
	public void checkForUpdate() {
		loadConfig();
	}

	public void loadConfig() {
		Path path = Path.of(configFilePath);

		if (!Files.exists(path)) {
			log.warn("Configuration file not found: " + configFilePath);
			return;
		}

		Properties properties = new Properties();

		try (InputStream inputStream = Files.newInputStream(path)) {
			properties.load(inputStream);

			String algorithm = properties.getProperty("load-balancer.algorithm");
			if (algorithm == null || algorithm.isBlank()) {
				log.warn("Algorithm property is missing or empty");
				return;
			}

			if (!isValidAlgorithm(algorithm)) {
				log.warn("Invalid load balancing algorithm: " + algorithm);
			}

			boolean updated = configManager.updateAlgorithm(algorithm);
			if (updated) {
				log.info("Load balancing algorithm updated to: " + algorithm);
			}

		} catch (Exception ex) {
			log.error("Unable to read external configuration file: " + ex);

		}
	}

	public boolean isValidAlgorithm(String algo) {
		return algo.equals("ROUND_ROBIN") || algo.equals("WEIGHTED_ROUND_ROBIN");
	}

}
