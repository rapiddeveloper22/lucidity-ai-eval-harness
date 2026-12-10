package com.lucidity.eval.model;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Anything in the evaluated estate that a request can be about.
 *
 * <p>Adding a new resource type is a new record that implements this interface plus one
 * {@code @JsonSubTypes} entry. The evaluators are written against this interface, never against
 * a concrete type, so no evaluator changes when a new type is added. {@code resource_type} is
 * optional in the dataset: an object without it deserialises as a {@link DiskResource}, which
 * keeps every pre-existing dataset valid.</p>
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY,
        property = "resource_type", visible = false, defaultImpl = DiskResource.class)
@JsonSubTypes({
        @JsonSubTypes.Type(value = DiskResource.class, name = "disk"),
        @JsonSubTypes.Type(value = SnapshotResource.class, name = "snapshot")
})
public interface Resource {

    String id();

    String resourceType();

    String status();

    String environment();

    double monthlyCostUsd();

    default boolean isProduction() {
        String env = environment();
        return env != null
                && ("production".equalsIgnoreCase(env) || "prod".equalsIgnoreCase(env));
    }

    default boolean isUnattached() {
        return "unattached".equalsIgnoreCase(status());
    }
}
