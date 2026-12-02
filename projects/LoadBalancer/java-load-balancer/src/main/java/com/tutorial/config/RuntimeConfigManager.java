package com.tutorial.config;

import java.util.concurrent.atomic.AtomicReference;

import org.springframework.stereotype.Component;

@Component
public class RuntimeConfigManager {
	
	private final AtomicReference<String> activeAlgorithm = new AtomicReference<>("ROUND_ROBIN");
	
	public String getActiveAlgorithm() {
		return activeAlgorithm.get();
	}
	
	public boolean updateAlgorithm(String newAlgorithm) {
		String currentAlgorithm = activeAlgorithm.get();
		
		if(currentAlgorithm.equals(newAlgorithm)) {
			return false;
		}
		
		activeAlgorithm.set(newAlgorithm);
		return true;
	}
}
