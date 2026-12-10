package com.poker.holdem.admin;

/** Where a deploy is ({@code deploys.status}). */
public enum DeployStatus {
    /** Asked for with Deploy latest; the server's deploy helper starts it within a minute. */
    REQUESTED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    /** Cancelled in Admin before the helper started it. */
    CANCELLED
}
