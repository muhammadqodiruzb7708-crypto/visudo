package dev.visudo.army;

import java.util.List;

/** A named list of job specs. */
public record Plan(String title, List<JobSpec> jobs) {
    public Plan {
        jobs = List.copyOf(jobs);
        if (title == null || title.isBlank()) title = "Missiya";
    }
}
