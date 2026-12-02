# Dynamic Load Balancer Configuration at Runtime Without Application Restart

## 1. Introduction

In a typical Spring Boot application, application-specific configurations are maintained in files such as `application.properties` or `application.yml`.

For example, consider a load balancer that supports multiple load-balancing algorithms:

- Round Robin
- Weighted Round Robin

We might configure the algorithm using the following property:

```properties
load-balancer.algorithm=ROUND_ROBIN
```

The application reads this property and uses the configured algorithm to distribute incoming requests across available backend servers.

However, consider a situation where we want to switch from Round Robin to Weighted Round Robin while the application is running.

If the application reads the property only during startup, changing the property file will not automatically update the running application's configuration. We would generally need to restart the application to load the new value.

This introduces an operational limitation.

For example:

- During normal traffic, Round Robin might be sufficient.
- During peak traffic, we might want to use Weighted Round Robin.
- We might want to change the routing strategy without interrupting incoming requests.

One solution is to implement **Dynamic Configuration**, where the application periodically reads an external configuration file and updates its active configuration without restarting.

In this section, we will understand how this works and how to implement it using Spring Boot and Java.


## 2. What Is Dynamic Configuration?

Dynamic configuration is an approach in which an application's configuration can be modified while the application is running.

Instead of reading all configuration values only during application startup, the application can periodically retrieve updated configuration values and apply them at runtime.

For example, suppose our external configuration file initially contains:

```properties
load-balancer.algorithm=ROUND_ROBIN
```

The application starts and uses Round Robin to distribute requests.

Later, we change the property to:

```properties
load-balancer.algorithm=WEIGHTED_ROUND_ROBIN
```

The running application detects this change and updates its active load-balancing strategy.

The application does not need to restart.

### Traditional Configuration vs Dynamic Configuration

| Traditional Configuration | Dynamic Configuration |
|---------------------------|-----------------------|
| Configuration is generally loaded during application startup. | Configuration can be refreshed while the application is running. |
| Changes may require an application restart. | Changes can be applied without restarting the application. |
| The application generally uses the startup configuration. | The application can use the latest valid configuration. |
| Suitable for relatively static settings. | Useful for settings that may change during runtime. |

### Important Distinction

Dynamic configuration does not mean that Spring Boot automatically reloads every property whenever a file changes.

If we directly modify an external properties file, Spring Boot does not automatically update all existing `@Value` fields or configuration beans.

We need to implement a mechanism that:

1. Reads the external file.
2. Detects configuration changes.
3. Validates the new values.
4. Updates the active configuration.
5. Ensures application components use the updated configuration.

That is exactly what we are implementing.


## 3. Why Use an External Configuration File?

Keeping configuration separate from application code is a useful software engineering practice.

Consider the following configuration:

```properties
load-balancer.algorithm=ROUND_ROBIN
```

If this property is maintained inside the application's packaged configuration, changing it may require modifying the application deployment artifact or using an externalized Spring configuration mechanism.

Instead, we can maintain a separate file:

```text
project-root/
│
├── src/
│   └── main/
│       └── java/
│
│
└── pom.xml
config/
│   └── load-balancer.properties
```

The external file contains:

```properties
load-balancer.algorithm=ROUND_ROBIN
```

The application reads this file directly.

### Benefits

**1. Separation of configuration and code**

Application logic and runtime configuration remain separate.

**2. Easier configuration changes**

We can update the algorithm without modifying Java source code.

**3. Runtime flexibility**

The application can detect configuration changes and apply them without restarting.

**4. Extensibility**

The same mechanism can later support other configurable properties, such as:

- Backend server URLs
- Backend server weights
- Maximum retry attempts
- Connection timeout
- Read timeout
- Health-check intervals

However, each setting needs its own application logic to interpret and apply the updated value.


## 4. How Does Runtime Configuration Reloading Work?

The overall implementation consists of four important components.

### 4.1 External Properties File

This file stores the configuration that we want to modify.

For our implementation:

```properties
load-balancer.algorithm=ROUND_ROBIN
```

The application reads the algorithm from this file.

### 4.2 External Configuration Loader

This component is responsible for reading the external file.

It uses Java's `Properties` class to load key-value pairs.

For example:

```java
Properties properties = new Properties();

try (InputStream inputStream = Files.newInputStream(path)) {
    properties.load(inputStream);
}
```

We can then retrieve a property using:

```java
String algorithm = properties.getProperty(
    "load-balancer.algorithm"
);
```

The `Properties` class is useful for reading simple key-value configuration files.

### 4.3 Scheduled Configuration Check

We need a mechanism to periodically check whether the configuration file has changed.

Spring Boot provides scheduling support through the `@Scheduled` annotation.

For example:

```java
@Scheduled(fixedDelay = 5000)
public void checkForConfigurationChanges() {
    loadConfiguration();
}
```

Here:

- `fixedDelay = 5000` means the next execution starts approximately five seconds after the previous execution completes.
- The method periodically reads the external configuration file.
- If the algorithm has changed, the active configuration is updated.

We also need to enable scheduling using:

```java
@EnableScheduling
```

### Why Use Scheduled Polling?

There are different ways to detect file changes.

One approach is to periodically read the file.

Another approach is to use Java's `WatchService` API to receive filesystem change events.

For this section, scheduled polling is easier to understand and implement.

It also gives us control over how frequently the application checks the configuration.

However, polling introduces a small delay between saving the file and applying the new configuration.

For example, with a five-second polling interval, the change may be detected on the next scheduled execution.

### 4.4 Runtime Configuration Manager

Once the application reads the updated value, we need to make it available to other components.

For this, we maintain the currently active algorithm in a dedicated configuration manager.

Conceptually:

```text
External Properties File
          |
          v
External Config Loader
          |
          v
Runtime Config Manager
          |
          v
Load Balancer Strategy Factory
          |
          v
Selected Load Balancing Strategy
```

The configuration manager acts as a central location for maintaining the active configuration.

Our load balancer does not need to read the external file directly.

It only needs to retrieve the currently active algorithm from the configuration manager.


## 5. Why Use AtomicReference?

One important aspect of dynamic configuration is thread safety.

A Spring Boot application usually processes multiple requests concurrently.

At the same time, a scheduled task may update the active algorithm.

Consider this situation:

- Thread 1 is processing an incoming request.
- Thread 2 is processing another request.
- The scheduled task detects a configuration change.
- The active algorithm changes from Round Robin to Weighted Round Robin.

We need a safe way to publish this updated value to all application threads.

Java provides `AtomicReference` for this purpose.

### What Is AtomicReference?

`AtomicReference` is a class from the `java.util.concurrent.atomic` package.

It allows us to store and update an object reference atomically.

For example:

```java
private final AtomicReference<String> activeAlgorithm =
        new AtomicReference<>("ROUND_ROBIN");
```

To retrieve the current value:

```java
String algorithm = activeAlgorithm.get();
```

To update the value:

```java
activeAlgorithm.set("WEIGHTED_ROUND_ROBIN");
```

The update is visible to other threads that subsequently read the reference.

### Why Not Use a Normal String Variable?

We could maintain the algorithm using:

```java
private String activeAlgorithm;
```

But if one thread updates this variable while another thread reads it, we need to consider visibility and synchronization.

`AtomicReference` provides atomic operations and the necessary memory visibility guarantees for this simple use case.

It is a convenient way to publish the latest active algorithm safely.

### Important Note

`AtomicReference` makes access to the reference thread-safe. It does not automatically make every operation performed using the referenced object thread-safe.

For our example, the referenced object is an immutable `String`, so this is a straightforward use case.


## 6. How Does the Application Detect a Configuration Change?

Reading a configuration file periodically does not necessarily mean that the configuration has changed.

We should compare the newly loaded value with the currently active value.

For example:

**Current configuration:**

```properties
load-balancer.algorithm=ROUND_ROBIN
```

**Newly loaded configuration:**

```properties
load-balancer.algorithm=ROUND_ROBIN
```

There is no change, so we do not need to update anything.

But consider:

**Current configuration:**

```properties
load-balancer.algorithm=ROUND_ROBIN
```

**Newly loaded configuration:**

```properties
load-balancer.algorithm=WEIGHTED_ROUND_ROBIN
```

Now the value is different, so we update the active algorithm.

Conceptually:

```java
if (!currentAlgorithm.equals(newAlgorithm)) {
    configManager.updateAlgorithm(newAlgorithm);
}
```

This avoids unnecessary updates when the configuration remains unchanged.

### Why Validate Configuration Before Updating?

External configuration files can contain invalid values.

For example:

```properties
load-balancer.algorithm=INVALID_ALGORITHM
```

If we directly apply this value, our strategy factory may not know which strategy to return.

Therefore, we should validate the new configuration before publishing it.

For example:

```java
private boolean isValidAlgorithm(String algorithm) {

    return algorithm.equals("ROUND_ROBIN")
            || algorithm.equals("WEIGHTED_ROUND_ROBIN");
}
```

Only supported algorithms should be accepted.

If the new value is invalid, the application should continue using the last valid configuration.

This is commonly known as retaining the **last known good configuration**.

It is an important principle when implementing runtime configuration updates.


## 7. How Does Dynamic Configuration Work With the Strategy Pattern?

In our load balancer, we already use the Strategy Design Pattern to support different load-balancing algorithms.

The strategy pattern allows us to define a common interface and provide multiple implementations.

For example:

```text
LoadBalancingStrategy
        |
        |-------------------------|
        |                         |
        v                         v
RoundRobinStrategy    WeightedRoundRobinStrategy
```

Each strategy implements the same interface:

```java
public interface LoadBalancingStrategy {

    Server selectServer(List<Server> servers);
}
```

The Round Robin implementation selects servers sequentially.

The Weighted Round Robin implementation selects servers based on their configured weights.

### The Problem With Startup-Only Strategy Selection

Suppose we select a strategy during application startup:

```java
private final LoadBalancingStrategy strategy;
```

If the selected strategy is stored permanently and never refreshed, changing the external property will not change the strategy being used.

The application may continue using Round Robin even after the configuration file has been updated.

### Dynamic Strategy Selection

To solve this, we use a strategy factory.

The factory reads the currently active algorithm from the runtime configuration manager.

Conceptually:

```java
public LoadBalancingStrategy getStrategy() {

    String algorithm = configManager.getActiveAlgorithm();

    switch (algorithm) {

        case "ROUND_ROBIN":
            return roundRobinStrategy;

        case "WEIGHTED_ROUND_ROBIN":
            return weightedRoundRobinStrategy;
    }
}
```

Now the strategy factory returns the strategy based on the latest active configuration.

The load balancer can use it as follows:

```java
Server selectedServer =
        strategyFactory.getStrategy().selectServer(healthyServers);
```

Whenever a new request needs server selection, the factory checks the active algorithm.

Therefore, after a configuration update, subsequent server selections can use the new strategy.

### Why Keep Strategy Instances as Spring Beans?

Notice that we are injecting the strategy implementations instead of creating new objects every time.

For example:

```java
private final LoadBalancingStrategy roundRobinStrategy;
private final LoadBalancingStrategy weightedRoundRobinStrategy;
```

This is important because our strategies maintain internal state.

Round Robin uses an `AtomicInteger` to maintain its selection counter.

If we created a new strategy object for every request, the counter would repeatedly start from its initial value.

By keeping the strategy instances as Spring-managed singleton beans, their internal state is preserved when we switch between strategies.


## 8. Complete Runtime Flow

Let's understand the complete execution flow.

### Application Startup

1. Spring Boot starts.
2. The `RuntimeConfigManager` initializes the active algorithm.
3. The `ExternalConfigLoader` reads the external properties file.
4. The initial algorithm is validated.
5. The runtime configuration manager is updated.
6. The application starts processing requests.

### During Request Processing

1. A request reaches the load balancer.
2. The load balancer asks the strategy factory for the active strategy.
3. The factory reads the current algorithm from the runtime configuration manager.
4. The factory returns the corresponding strategy.
5. The strategy selects a healthy backend server.
6. The load balancer forwards the request.

### When the Configuration Changes

1. A developer modifies the external properties file.
2. The scheduled task executes.
3. The external configuration loader reads the updated file.
4. The new algorithm is validated.
5. The loader compares it with the active algorithm.
6. If the value has changed, the configuration manager updates the active algorithm.
7. Subsequent requests use the newly selected strategy.

### Flow Diagram

```text
                Application Startup
                        |
                        v
              Read External Properties
                        |
                        v
                Validate Algorithm
                        |
                        v
              RuntimeConfigManager
                        |
                        v
                 Application Ready
                        |
                        v
                 Incoming Request
                        |
                        v
              Strategy Factory Reads
               Current Configuration
                        |
                        v
               Select Load Balancing
                     Strategy
                        |
                        v
                Select Backend Server


        -----------------------------------
                 Scheduled Task
             Executes Every 5 Seconds
                        |
                        v
              Read External File
                        |
                        v
              Has Value Changed?
                   /       \
                 No         Yes
                 |           |
                 v           v
             Do Nothing   Validate Value
                              |
                              v
                       Is It Valid?
                        /       \
                      No         Yes
                      |           |
                      v           v
                Keep Previous  Update Runtime
                Configuration  Configuration
                                   |
                                   v
                            Future Requests
                            Use New Strategy
```


## 9. Example: Switching Between Load Balancing Algorithms

Let's understand the behavior with an example.

Assume we have two backend servers:

| Backend Server | Weight |
|---|---:|
| Server 1 | 3 |
| Server 2 | 1 |

### Initial Configuration

```properties
load-balancer.algorithm=ROUND_ROBIN
```

The application uses Round Robin.

Expected request distribution:

| Request | Selected Server |
|---|---|
| 1 | Server 1 |
| 2 | Server 2 |
| 3 | Server 1 |
| 4 | Server 2 |

Both servers receive requests in an alternating sequence.

### Updated Configuration

Now change the external configuration:

```properties
load-balancer.algorithm=WEIGHTED_ROUND_ROBIN
```

The scheduled task detects the change and updates the active algorithm.

The next selections follow the weighted sequence:

| Request | Selected Server |
|---|---|
| 1 | Server 1 |
| 2 | Server 1 |
| 3 | Server 1 |
| 4 | Server 2 |

Server 1 receives more requests because its configured weight is higher.

The important point is that the application switches the algorithm without restarting.

The sequence shown is illustrative. The actual first selected server depends on the strategy's existing counter state.


## 10. What Happens If the Configuration File Contains Invalid Values?

Runtime configuration should be handled carefully.

Consider the following scenarios.

| Scenario | Expected Behavior |
|----------|-------------------|
| Valid algorithm is configured | Apply the new algorithm. |
| Same algorithm is configured | Do not perform an unnecessary update. |
| Unsupported algorithm is configured | Reject the new value and retain the previous configuration. |
| Configuration file is missing | Log an error or warning and retain the previous configuration. |
| File cannot be read | Retain the previous configuration. |
| Algorithm property is missing | Reject the update and retain the previous configuration. |

This approach helps prevent an incorrect configuration from affecting the running application.

### Why Is Last Known Good Configuration Important?

Imagine that the application is successfully using Weighted Round Robin.

Someone accidentally changes the external file to:

```properties
load-balancer.algorithm=UNKNOWN
```

If we replace the active configuration without validation, subsequent requests may fail because the strategy factory does not recognize the algorithm.

Instead, we validate the new value first.

If validation fails, the previous active configuration remains unchanged.

This makes runtime configuration updates safer.


## 11. Does Dynamic Configuration Mean Zero Downtime?

Dynamic configuration can help avoid application restarts for supported configuration changes.

However, it is important to understand what it does and does not guarantee.

In our example, changing the active algorithm does not require the Spring Boot application to stop.

Incoming requests can continue to be processed while the configuration is updated.

However, this does not automatically guarantee that every request in progress will use the same algorithm.

For example:

- A request may already have selected Round Robin before the configuration update.
- The scheduled task may update the active algorithm.
- The next request may select Weighted Round Robin.

This is generally acceptable for our use case.

The goal is to make subsequent server selections use the latest active configuration without restarting the application.


## 12. Other Configurations That Can Be Updated Dynamically

The same approach can be extended to other load balancer configurations.

For example:

```properties
load-balancer.algorithm=WEIGHTED_ROUND_ROBIN
load-balancer.max-attempts=3
load-balancer.connect-timeout=2000
load-balancer.read-timeout=3000
```

We could also configure backend servers and their weights.

However, reading a new property does not automatically change the behavior of the application.

Each component must consume the updated value.

For example:

| Configuration | Component That Must Apply the Change |
|---------------|--------------------------------------|
| Algorithm | Strategy factory |
| Maximum retry attempts | Retry logic |
| Connection timeout | HTTP client configuration |
| Read timeout | HTTP client configuration |
| Backend server list | Server registry |
| Server weights | Weighted Round Robin strategy |

This is an important distinction.

**Reading configuration and applying configuration are two separate responsibilities.**

For example, changing a timeout property does not automatically reconfigure an already-created HTTP client. The client may need to be rebuilt or otherwise reconfigured.

Similarly, changing backend server URLs requires updating the active server registry safely.

For this section, we have intentionally limited the implementation to algorithm switching.


## 13. Scheduled Polling vs File Watcher

There are multiple approaches to detecting external file changes.

### Approach 1: Scheduled Polling

We periodically check the configuration file using Spring's `@Scheduled`.

Example:

```java
@Scheduled(fixedDelay = 5000)
public void checkConfiguration() {
    loadConfiguration();
}
```

**Advantages:**

- Simple to implement.
- Easy to understand.
- Works with the existing Spring scheduling mechanism.
- Easy to control the checking interval.

**Disadvantages:**

- Changes are not detected immediately.
- The file is checked even when no changes have occurred.
- Very frequent polling can introduce unnecessary file I/O.

### Approach 2: Java WatchService

Java provides `WatchService` through the `java.nio.file` package.

It can monitor filesystem events such as:

- File creation
- File modification
- File deletion

Instead of repeatedly reading the file, the application can wait for filesystem events.

**Advantages:**

- Can react more quickly to file changes.
- Avoids repeated polling when the file remains unchanged.

**Disadvantages:**

- Requires additional implementation.
- Filesystem events can behave differently across operating systems and filesystems.
- File replacement and editor save behavior need careful handling.

For a small Spring Boot tutorial, scheduled polling is a good starting point.


## 14. Limitations of This Implementation

Although the approach works well for our demonstration, there are some limitations to consider before using it in production.

### 14.1 Polling Delay

The configuration is checked every five seconds.

Therefore, a change may take up to approximately five seconds to be detected, plus the time required to read and validate the file.

### 14.2 Multiple Application Instances

Suppose our load balancer is deployed across three application instances.

If each instance reads its own local configuration file, changing the file on one instance will not automatically update the other two instances.

All instances need access to the updated configuration, or we need a centralized configuration-distribution mechanism.

### 14.3 Atomic File Updates

An application may read a file while another process is writing to it.

This can result in an incomplete or partially updated configuration.

A safer operational approach is to write the new configuration to a temporary file, validate it, and then replace the original file using an atomic move where the filesystem supports it.

The application should still validate every loaded configuration before applying it.

### 14.4 Configuration Validation

As the number of configuration properties increases, validation becomes more important.

For example:

- Retry attempts should be positive.
- Timeouts should be valid positive values.
- Algorithm names should be supported.
- Backend URLs should be valid.
- Server weights should be positive.

Invalid configuration should never replace a working configuration.

### 14.5 Configuration Consistency

If multiple properties are updated together, we should avoid applying only part of a configuration.

For example, if the algorithm and server weights are changed together, both should be validated before publishing the new configuration.

A production-ready implementation can load all properties into an immutable configuration snapshot and publish that snapshot atomically.


## 15. How Can This Be Improved for Production?

The approach demonstrated in this section is useful for understanding dynamic configuration, but production applications may need a more comprehensive solution.

Some possible improvements include:

**1. Immutable Configuration Snapshot**

Instead of maintaining each setting independently, load all settings into a configuration object and publish the entire object atomically after validation.

This helps ensure that related configuration properties are applied consistently.

**2. Centralized Configuration Management**

For distributed applications, maintaining separate configuration files on every application instance can become difficult.

A centralized configuration system can distribute updated settings to multiple instances.

Examples include:

- Spring Cloud Config
- Consul
- Kubernetes ConfigMaps

**3. Configuration Versioning**

Maintain a configuration version or revision number to track which configuration is currently active.

This makes troubleshooting easier.

**4. Logging and Monitoring**

Log configuration changes, including the old and new values.

This helps identify when an application changed its behavior and why.

**5. Rollback Support**

If a newly published configuration causes unexpected behavior, the system should provide a way to restore the previous valid configuration.


## 16. Key Takeaways

Let's summarize what we learned.

1. Dynamic configuration allows applications to update supported settings without restarting.
2. An external properties file can store runtime configuration separately from application code.
3. Java's `Properties` class can read key-value configuration.
4. Spring's `@Scheduled` annotation can periodically check for configuration changes.
5. `AtomicReference` provides a thread-safe way to publish the currently active algorithm.
6. Configuration should be validated before it is applied.
7. The Strategy Design Pattern allows us to switch between different load-balancing algorithms.
8. The strategy factory can select the active strategy using the latest configuration.
9. Existing strategy instances should be reused when they maintain internal state.
10. Reading a new property and applying it to the application are separate responsibilities.

The main takeaway is that **we can change the behavior of a running Spring Boot application by dynamically updating its configuration and ensuring that application components consume the latest valid values.**


## 17. Possible Future Enhancements

After implementing dynamic algorithm switching, we can extend the same concept to support:

- Dynamically adding and removing backend servers.
- Updating backend server weights.
- Changing retry attempts without restarting.
- Updating connection and read timeouts.
- Dynamically enabling or disabling circuit breakers.
- Updating health-check intervals.
- Centralized configuration management across multiple load balancer instances.

These enhancements can make our load balancer more flexible and configurable.


**Conclusion**

In this section, we explored how to dynamically change the load-balancing algorithm in a Spring Boot application without restarting it.

We used an external properties file, scheduled configuration checks, `AtomicReference`, and the Strategy Design Pattern to implement runtime algorithm switching.

This is a useful example of how externalized configuration and dynamic configuration management can improve the flexibility of backend applications.