# Full Stack Engineer — Tech Assessment
 
## Context
 
You are building a workflow automation system. A pipeline is a directed graph of tasks. Tasks may run in parallel or depend on other tasks completing first. Users define pipelines, queue them for execution, and monitor their progress.
 
## User stories
 
1. As a user, I can define a pipeline by giving it a name and specifying its tasks, including which tasks depend on which.
2. As a user, I can queue a pipeline for execution so the system runs its tasks in the correct order, respecting dependencies and running independent tasks concurrently where possible.
3. As a user, I can see a list of my pipelines and the current status of each one at a glance.
4. As a user, I can trigger a new pipeline execution from the UI without touching the API directly.
5. As a user, I can inspect a pipeline execution to see the state of each individual task, when it ran, how long it took, and what went wrong if it failed.
## Constraints
 
- The system must handle task failures gracefully — a single task failure should not silently corrupt the pipeline state.
- The UI must stay current as tasks complete without requiring a manual refresh.
- Everything must run locally from a single command.
## What to submit
 
A git repository with intact history and a README that covers how to run the system and the tradeoffs you made.
 