package com.tutorial.loadbalancer.factory;

import org.springframework.stereotype.Component;

import com.tutorial.config.RuntimeConfigManager;
import com.tutorial.constants.LoadBalancingAlgorithm;
import com.tutorial.loadbalancer.strategy.LoadBalancingStrategy;
import com.tutorial.loadbalancer.strategy.RoundRobinStrategy;
import com.tutorial.loadbalancer.strategy.WeightedRoundRobinStrategy;

@Component
public class LoadBalancingStrategyFactory {

	private RoundRobinStrategy rrStrategy;
	private WeightedRoundRobinStrategy wrrStrategy;
	private RuntimeConfigManager configManager;

	public LoadBalancingStrategyFactory(RoundRobinStrategy rrStrategy, WeightedRoundRobinStrategy wrrStrategy, 
			RuntimeConfigManager configManager) {
		this.rrStrategy = rrStrategy;
		this.wrrStrategy = wrrStrategy;
		this.configManager = configManager;
	}

	public LoadBalancingStrategy getStrategy() {
		LoadBalancingAlgorithm algo = LoadBalancingAlgorithm
				.valueOf(this.configManager.getActiveAlgorithm().toUpperCase());

		return switch (algo) {
		case ROUND_ROBIN -> rrStrategy;
		case WEIGHTED_ROUND_ROBIN -> wrrStrategy;
		};
	}

}