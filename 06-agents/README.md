# Module 06: Agentic Patterns

This module demonstrates five fundamental **agentic workflow patterns** for building effective LLM-based systems using Spring AI. Each pattern is implemented as an interactive demo you can run and explore in a web UI.

## Table of Contents

- [What You'll Learn](#what-youll-learn)
- [Prerequisites](#prerequisites)
- [What Are Agents?](#what-are-agents)
- [Patterns](#patterns)
- [How This Uses Spring AI](#how-this-uses-spring-ai)
- [Run the Application](#run-the-application)
- [How Each Pattern Works](#how-each-pattern-works)
  - [1. Chain Workflow](#1-chain-workflow)
  - [2. Parallelization Workflow](#2-parallelization-workflow)
  - [3. Routing Workflow](#3-routing-workflow)
  - [4. Orchestrator-Workers](#4-orchestrator-workers)
  - [5. Evaluator-Optimizer](#5-evaluator-optimizer)
- [Spring AI Agent: A Typed Agent Graph](#spring-ai-agent-a-typed-agent-graph)
- [Best Practices](#best-practices)
- [Next Steps](#next-steps)

> **Presentation materials:** You can use the [included PowerPoint presentation](../presentations/06-agentic-patterns-with-spring-ai.pptx) to present this module's content to others.

## What You'll Learn

In Modules 01-04 you built single-step interactions: one prompt, one response, optionally enhanced with memory, retrieval, or tools. Real-world problems often need more than one model call. In this module you'll learn the five core **agentic workflow patterns** — chaining, parallelization, routing, orchestrator-workers, and evaluator-optimizer — that combine multiple LLM calls into reliable, multi-step systems. Each pattern ships as an interactive demo you can run and explore in the browser. Finally, you'll see where these ideas are heading with **Spring AI Agent**, a new incubating Spring project: a sixth demo builds a typed graph of agents that races three searches in parallel and pauses for your approval.

## Prerequisites

- Completed [Module 01 - Introduction](../01-introduction/README.md) (Microsoft Foundry resources deployed)
- Java 25 (Spring AI itself supports Java 17+, but this repo targets Java 25 via Spring Boot 4)
- Maven 3.9+
- `.env` file in root directory with Azure credentials (created by `azd up` in Module 01)

## What Are Agents?

In previous modules, every interaction with the LLM followed the same pattern: **you send one prompt, you get one response**. That works for simple tasks — answering a question, classifying sentiment, generating a summary. But real-world problems are rarely that simple.

Consider these tasks:
- "Analyze this quarterly report and produce a formatted summary" — requires **multiple sequential steps** (extract data → normalize → sort → format)
- "Translate this document into French, Spanish, and German" — requires **parallel processing** of independent subtasks
- "Handle this customer support ticket" — requires **classifying** the issue first, then routing to a specialized handler
- "Write production-ready code for a thread-safe counter" — requires **iterative refinement** with quality checks

No single LLM call can reliably handle these. You need to **orchestrate multiple LLM calls** — chaining them, running them in parallel, routing between them, or looping until quality criteria are met. This orchestration is what makes a system "agentic."

Think of it as a progression:

| Level | What It Does | Example |
|-------|-------------|---------|
| **Single LLM call** | One prompt → one response | "Summarize this text" |
| **Enhanced LLM** | LLM enhanced with retrieval, tools, memory | "Search the docs and answer my question" (RAG, Module 03) |
| **Workflow** | Multiple LLM calls orchestrated through **predefined code paths** | "Extract → standardize → sort → format" (this module) |
| **Autonomous Agent** | LLM **dynamically decides** its own next steps and tool usage | "Figure out how to complete this task on your own" |

In [Module 01](../01-introduction/README.md) you built stateless and stateful chat. In [Module 02](../02-prompt-engineering/README.md) you learned prompt engineering. In [Module 03](../03-rag/README.md) you added retrieval. In [Module 04](../04-tools/README.md) you gave the LLM tools. Each module added a new capability. **This module combines them into orchestrated workflows** — the final step before fully autonomous agents.

### The Enhanced LLM

Before we look at workflows, start with the core unit you'll orchestrate: an **enhanced LLM**.

An enhanced LLM is a normal LLM call with extra capabilities around it, such as retrieval, tool access, and memory. Unlike a plain LLM that only generates text from its training data, an enhanced LLM can reach outside itself — querying live data sources, invoking external tools, and maintaining conversational context — making it far more capable for real-world tasks:

![Enhanced LLM — the building block of agentic systems](images/agentic-systems-overview.png)

In this course, augmentation means the model can:
- **Retrieve** relevant context from external data (RAG from [Module 03](../03-rag/README.md))
- **Call tools** to perform actions (APIs, databases, code execution from [Module 04](../04-tools/README.md))
- **Remember** prior turns in a conversation (chat memory from [Module 01](../01-introduction/README.md))

One enhanced LLM is enough for many single-step tasks. But real applications often need multi-step execution: one result feeds the next step, several steps run in parallel, or output is evaluated and refined before returning.

That orchestration layer is what this module focuses on. The five patterns below show practical ways to combine enhanced LLM calls into reliable workflows.

## Patterns

| # | Pattern | Description | Key Benefit |
|---|---------|-------------|-------------|
| 1 | **Chain Workflow** | Sequential LLM calls — each step transforms the previous output | High accuracy via decomposition |
| 2 | **Parallelization** | Concurrent LLM calls for independent subtasks or voting | Throughput & multi-perspective |
| 3 | **Routing Workflow** | Classifies input and routes to the best-fit handler | Specialization |
| 4 | **Orchestrator-Workers** | Central LLM decomposes tasks, delegates to workers | Adaptive problem-solving |
| 5 | **Evaluator-Optimizer** | Iterative generate → evaluate → refine loop | Best quality via refinement |

A sixth demo rebuilds these ideas with **Spring AI Agent**: see [Spring AI Agent: A Typed Agent Graph](#spring-ai-agent-a-typed-agent-graph).

## How This Uses Spring AI

This module inherits `spring-ai-starter-model-openai` and `spring-ai-client-chat` from the root [pom.xml](../pom.xml) (see [Module 01](../01-introduction/README.md#how-this-uses-spring-ai)). The five agentic patterns need nothing more: they are all orchestrated through `ChatClient`. The [Spring AI Agent showcase](#spring-ai-agent-a-typed-agent-graph) adds `spring-ai-agent` and `spring-ai-agent-checkpoint`, plus `spring-ai-agent-test` for its tests. The project is incubating, so the Spring AI BOM doesn't manage it yet: the root POM pins its version in `spring.ai.agent.version`. This module's [pom.xml](pom.xml) declares those three and Thymeleaf for the web UI.

The `application.yaml` is the same chat-model configuration as earlier modules ([application.yaml](src/main/resources/application.yaml)):

```yaml
spring:
  ai:
    openai:
      base-url: ${AZURE_OPENAI_ENDPOINT}
      api-key: ${AZURE_OPENAI_API_KEY}
      microsoft-deployment-name: ${AZURE_OPENAI_FAST_DEPLOYMENT}
      chat:
        model: ${AZURE_OPENAI_FAST_DEPLOYMENT}
```

The difference in this module is how `ChatClient` calls are **orchestrated** — chained, parallelized, routed, delegated, or looped — rather than executed as single calls.

## Run the Application

1. **Set environment variables** in the root `.env` file:
   ```
   AZURE_OPENAI_ENDPOINT=https://your-endpoint.openai.azure.com/
   AZURE_OPENAI_API_KEY=your-api-key
   AZURE_OPENAI_FAST_DEPLOYMENT=your-fast-deployment-name
   ```

2. **Build and run:**

   **Option 1: Using Spring Boot Dashboard (Recommended for VS Code users)**

   The dev container includes the Spring Boot Dashboard extension, which provides a visual interface to manage all Spring Boot applications. You can find it in the Activity Bar on the left side of VS Code (look for the Spring Boot icon).

   From the Spring Boot Dashboard, you can:
   - See all available Spring Boot applications in the workspace
   - Start/stop applications with a single click
   - View application logs in real-time
   - Monitor application status

   Simply click the play button next to "spring-ai-agents" to start this module, or start all modules at once.

   <img src="images/dashboard.png" alt="Spring Boot Dashboard" width="300"/>

   **Option 2: Using shell scripts**

   Start all web applications (all modules 01-06):

   **Bash:**
   ```bash
   cd ..  # Go to root directory
   ./start-all.sh
   ```

   **PowerShell:**
   ```powershell
   cd ..  # Go to root directory
   .\start-all.ps1
   ```

   Or start just this module:

   ```bash
   # From this directory
   ./start.sh        # Linux/Mac
   .\start.ps1       # Windows PowerShell
   ```

3. **Open the dashboard:** [http://localhost:8086](http://localhost:8086)


## How Each Pattern Works

Each of the five patterns follows the same teaching flow: first you see **how the pattern is wired** (the architecture diagram), then you read the code that implements it, and finally you **try it live in the browser** using the built-in demo UI.

Open [http://localhost:8086](http://localhost:8086) once the app is running and follow along.

### 1. Chain Workflow

Some tasks are too complex for a single prompt. Asking one LLM call to "extract the numbers from this text, normalize them to percentages, sort them, and format the result as a table" often produces inconsistent output — the model tries to do everything at once and skips steps. The **Chain Workflow** breaks the job into a pipeline of focused LLM calls, where each step has a single responsibility and receives the previous step's output as input.

<img src="images/chain-workflow.png" alt="Chain Workflow architecture" width="700"/>

*The input flows through four specialized LLM calls — Extract → Standardize → Sort → Format — and each step transforms the output of the previous one.*

Implementation: [ChainWorkflow.java](src/main/java/com/example/springai/agents/patterns/ChainWorkflow.java)

**When to use:** Tasks with clear sequential steps where you want to trade latency for higher accuracy, and each step builds on the previous step's output.

**Try it in the UI:** Click the **Q3 Performance Report** or **Health Report** example button on the Chain Workflow demo page (or paste your own metrics-heavy text), then click **Run Chain**. You'll see each step's intermediate output, so you can watch the raw text get extracted, standardized, sorted, and finally formatted as a markdown table.

<img src="images/chain-ui.png" alt="Chain Workflow demo page" width="700"/>

*The Chain Workflow demo page — enter your input, run the pipeline, and inspect the output of every step in the chain.*

> **🤖 Try with [GitHub Copilot](https://github.com/features/copilot) Chat:** Open [`ChainWorkflow.java`](src/main/java/com/example/springai/agents/patterns/ChainWorkflow.java) and ask:
> - "Why is prompt chaining more accurate than one big prompt for multi-step tasks?"
> - "How would I add a validation/gate step between two chain steps to catch bad output early?"
> - "What's the latency trade-off and how could I parallelize independent steps?"

### 2. Parallelization Workflow

What if you need to run the same prompt against many inputs, or get several independent perspectives on one input? Running LLM calls sequentially wastes time when they don't depend on each other. The **Parallelization Workflow** fans out independent calls across a thread pool and gathers the results in order.

<img src="images/parallelization-workflow.png" alt="Parallelization Workflow architecture" width="700"/>

*The same prompt is dispatched to N workers concurrently; each worker processes one input, and results are returned in the original order.*

Implementation: [ParallelizationWorkflow.java](src/main/java/com/example/springai/agents/patterns/ParallelizationWorkflow.java)

**When to use:** Processing large volumes of similar but independent items, tasks requiring multiple independent perspectives, or when processing time is critical and tasks are parallelizable.

**Try it in the UI:** Click **Stakeholder Analysis** or **Multi-Language Translation** to load a pre-filled batch, then click **Run in Parallel**. Notice how the total time is roughly the slowest single call, not the sum of all calls.

<img src="images/parallelization-ui.png" alt="Parallelization Workflow demo page" width="700"/>

*The Parallelization demo — submit a batch of inputs and watch them processed concurrently, with per-item results returned in order.*

> **🤖 Try with [GitHub Copilot](https://github.com/features/copilot) Chat:** Open [`ParallelizationWorkflow.java`](src/main/java/com/example/springai/agents/patterns/ParallelizationWorkflow.java) and ask:
> - "When should I use sectioning vs voting, and what problems does each solve?"
> - "How do I choose the right `nWorkers` value to balance throughput against rate limits?"
> - "What happens if one parallel call fails, and how do I add retries without blocking the rest?"

### 3. Routing Workflow

Not every request should go to the same handler. A customer support message about a billing issue needs very different handling from one asking a technical question. The **Routing Workflow** uses an LLM as a classifier: it reads the input, picks the best route, and forwards the request to a prompt that's specialized for that category.

<img src="images/routing-workflow.png" alt="Routing Workflow architecture" width="700"/>

*A classifier LLM labels the input (e.g., billing / technical / general), then the request is dispatched to the specialized prompt for that label.*

Implementation: [RoutingWorkflow.java](src/main/java/com/example/springai/agents/patterns/RoutingWorkflow.java)

**When to use:** Complex tasks with distinct categories of input that require different handling or specialized processing.

**Try it in the UI:** Click the **Billing Issue**, **Technical Issue**, or **General Inquiry** example, then click **Route Request**. The demo shows which route the classifier picked and the response generated by that route's dedicated prompt.

<img src="images/routing-ui.png" alt="Routing Workflow demo page" width="700"/>

*The Routing demo — see the chosen route alongside the specialized response, so you can verify the classifier is picking correctly.*

> **🤖 Try with [GitHub Copilot](https://github.com/features/copilot) Chat:** Open [`RoutingWorkflow.java`](src/main/java/com/example/springai/agents/patterns/RoutingWorkflow.java) and ask:
> - "Why is a small routing LLM better than stuffing all cases into one big prompt?"
> - "How do I improve routing accuracy when categories overlap or the input is ambiguous?"
> - "Can I replace the LLM router with a cheaper classifier (embeddings or rules) for known cases?"

### 4. Orchestrator-Workers

Some tasks can't be broken down in advance — the subtasks depend on the input itself. Writing a product description in "formal," "conversational," and "technical" voices sounds straightforward, but the actual angles worth exploring vary per product. The **Orchestrator-Workers** pattern uses a central LLM to **plan** the subtasks dynamically, then dispatches each one to a worker LLM.

<img src="images/orchestrator-workers.png" alt="Orchestrator-Workers architecture" width="700"/>

*The orchestrator LLM decides what subtasks are needed, spawns a worker per subtask, and then synthesizes their outputs into a final result.*

Implementation: [OrchestratorWorkers.java](src/main/java/com/example/springai/agents/patterns/OrchestratorWorkers.java)

**When to use:** Complex tasks where subtasks can't be predicted upfront and require adaptive problem-solving.

**Try it in the UI:** Click **API Documentation**, **Product Launch**, or **Onboarding Guide** to load a sample task, then click **Orchestrate**. You'll see the orchestrator's plan, each worker's output, and how the pattern adapts per input.

<img src="images/orchestrator-ui.png" alt="Orchestrator-Workers demo page" width="700"/>

*The Orchestrator-Workers demo — inspect the plan the orchestrator produces and the independent worker responses that back it.*

> **🤖 Try with [GitHub Copilot](https://github.com/features/copilot) Chat:** Open [`OrchestratorWorkers.java`](src/main/java/com/example/springai/agents/patterns/OrchestratorWorkers.java) and ask:
> - "How is orchestrator-workers different from a fixed chain — when does the dynamic split pay off?"
> - "How do I keep the orchestrator's JSON plan reliable and avoid parsing errors?"
> - "Could workers run in parallel once the orchestrator has decomposed the task?"

### 5. Evaluator-Optimizer

The first output of an LLM is rarely its best. Instead of hoping the initial answer is good enough, the **Evaluator-Optimizer** pattern pairs a **generator** LLM with an **evaluator** LLM: the generator proposes an answer, the evaluator grades it (PASS / NEEDS_IMPROVEMENT / FAIL), and any feedback is looped back into the next generation attempt until the answer is good enough or a max-iterations cap is reached.

<img src="images/evaluator-optimizer.png" alt="Evaluator-Optimizer architecture" width="700"/>

*Generate → evaluate → refine — the loop continues until the evaluator returns PASS or the iteration limit is hit.*

Implementation: [EvaluatorOptimizer.java](src/main/java/com/example/springai/agents/patterns/EvaluatorOptimizer.java)

**When to use:** Tasks with clear evaluation criteria where iterative refinement provides measurable value (e.g., code generation, translation, content creation).

**Try it in the UI:** Click **Thread-Safe Counter**, **Email Validator**, or **Creative Writing** to load a sample prompt, then click **Generate & Evaluate**. Watch each iteration's draft, the evaluator's feedback, and how the output improves.

<img src="images/evaluator-ui.png" alt="Evaluator-Optimizer demo page" width="700"/>

*The Evaluator-Optimizer demo — every iteration shows the generator's draft and the evaluator's verdict, so you can see the refinement loop in action.*

> **🤖 Try with [GitHub Copilot](https://github.com/features/copilot) Chat:** Open [`EvaluatorOptimizer.java`](src/main/java/com/example/springai/agents/patterns/EvaluatorOptimizer.java) and ask:
> - "What makes a good evaluator prompt — how do I avoid it being too lenient or too strict?"
> - "How do I decide a max iteration count and stop conditions to avoid infinite refinement loops?"
> - "How would I plug in a non-LLM evaluator (unit tests, schema validation) for deterministic checks?"

## Spring AI Agent: A Typed Agent Graph

The five patterns above are plain Java around `ChatClient`, which is the clearest way to learn them. [Spring AI Agent](https://github.com/spring-projects-experimental/spring-ai-agent) is a new Spring project that turns these ideas into building blocks. It is **incubating**: version 0.8.0 builds on Spring AI 2.1, its API may still change, and the Spring team plans to merge it into Spring AI 3.0 (see the [announcement](https://spring.io/blog/2026/12/03/spring-ai-agent-announcement/)). This module's sixth demo uses it.

What it adds:

- **`Agent<I, O>`** — one interface for any agent, typed by its input and output, which are usually records. `ChatClientAgent` exposes an existing `ChatClient` as an agent.
- **Type-safe graphs** — `Graph<I, O>` and `Node<I, O>`, where the compiler checks that every edge connects compatible nodes. A `GraphAgent` orchestrates other agents (subagents) as its nodes, and a `ModelGraphAgent` is itself a graph of model and tool calls.
- **Parallel nodes** — `AgentNodes.parallel(..)` runs branches at the same time until a `SelectionPolicy` decides: `all()`, `first()`, `atLeast(n, timeout)` and more.
- **Durability and human in the loop** — the `CheckpointFeature` saves a run after every node. An interrupt node pauses the run until a person answers, and the run resumes where it stopped.
- **A virtual-thread-friendly API** — `agent.run(..)` returns an `AgentRun` whose events are a [stream-source](https://spring.io/blog/2026/12/01/stream-source-announcement) `Source<T>`, read with a plain blocking loop.

The five patterns map onto these building blocks:

| Pattern | With Spring AI Agent |
|---------|----------------------|
| Chain | `Graph.sequence(first).then(second).then(third)` |
| Parallelization | `AgentNodes.parallel(..)` with `SelectionPolicy.all()` |
| Routing | A classifier node, then one conditional edge per route |
| Orchestrator-Workers | A `GraphAgent` whose nodes are subagents, or agents handed to a model as tools with `AgentTools` |
| Evaluator-Optimizer | A cycle: an edge from the evaluator back to the generator until the evaluation passes |

### The Rebooking Graph

The demo rebooks a passenger whose flight was cancelled. The graph has four nodes, each typed by the record it reads and the record it returns:

```
start → triage → rebook ─────────────────────────→ policyCheck ── clean ──→ end
                 (race: flights | partners | rail)      └─ flagged → approve (pause) → end
```

- **triage** — a `ChatClientAgent` turns the passenger's message into a typed `Disruption`. It runs on the same `ChatClient` as the five patterns, so the logging advisor still shows its request and response.
- **rebook** — three search agents race in parallel. Each is a `ModelGraphAgent` with its own instructions and only its own (fake) booking tools. `SelectionPolicy.first()` keeps the first option found and cancels the other searches, all within 30 seconds.
- **policyCheck** — plain Java, no model. Our own flights are booked at once; a partner airline or a train needs a person's approval.
- **approve** — an interrupt node pauses the run and asks a question. Your answer becomes the node's output.

Implementation: [RebookingAgentConfig.java](src/main/java/com/example/springai/agents/showcase/RebookingAgentConfig.java)

```java
Node<Disruption, Offer> rebook = AgentNodes.parallel("rebook",
        List.of(search("flights", ...), search("partners", ...), search("rail", ...)),
        SelectionPolicy.<Option>first().withTimeout(Duration.ofSeconds(30)),
        RebookingAgentConfig::firstOffer, Offer.class);

Graph<String, Booking> graph = Graph.builder()
        .inputType(String.class)
        .outputType(Booking.class)
        .build(g -> g.edge(g.start, triage)
                .edge(triage, rebook)
                .edge(rebook, policyCheck)
                .edge(policyCheck, g.end, Review::isClean, review -> new Booking(review.offer(), true, "..."))
                .conditionalEdge(policyCheck, approve, review -> !review.isClean())
                .edge(approve, g.end));

Agent<String, Booking> agent = GraphAgent.builder(graph)
        .enable(new CheckpointFeature(checkpoints))
        .build();
```

Try connecting `triage` straight to `policyCheck`: it doesn't compile, because a `Disruption` is not an `Offer`.

[RebookingService.java](src/main/java/com/example/springai/agents/showcase/RebookingService.java) starts each run and follows it as it happens. `agent.run(..)` runs the graph on its own thread, and the service reads the run's events with a plain loop, forwarding each one to the live log:

```java
try (AgentRun<Booking> run = agent.run(message, RunIdentification.random(), false)) {
    Source<AgentEvent> events = run.events();
    while (events.receiveNext()) {
        switch (events.next()) {
            case RunCompletedEvent completed -> ...   // booked or declined
            case RunInterruptedEvent paused -> ...    // waiting for a person
            ...
        }
    }
}
```

Each `receiveNext()` blocks, which costs very little on a virtual thread, so this module turns them on with `spring.threads.virtual.enabled`. When a run pauses, the service keeps its run id, and your decision resumes it with `agent.resumeRun(runId, decision)`. Thanks to the checkpoints, resuming doesn't call the triage agent or the searches again.

**Try it in the UI:** Open the **Spring AI Agent Graph** card, click **Deadline Tonight**, then click **Rebook Passenger**. Watch the live log: the triage agent answers, the three searches start together, one of them calls its tool and wins, and the others are cancelled. Whichever search answers first wins, so the result changes from run to run. If our own flight wins, it's booked at once. If a partner airline or a train wins, the run pauses for you: approve or decline, and the log shows it resuming from the checkpoint without searching again.

<img src="images/rebooking-ui.png" alt="Spring AI Agent rebooking demo paused for approval, with the live event log" width="700"/>

*The rebooking demo — the train search won the race, so the run paused for approval. The live log shows the three searches starting at the same moment and each tool call.*

The tests in [RebookingServiceTest.java](src/test/java/com/example/springai/agents/showcase/RebookingServiceTest.java) run the real graph offline with `ScriptedChatModel` from `spring-ai-agent-test`, and choose which search wins the race.

> **🤖 Try with [GitHub Copilot](https://github.com/features/copilot) Chat:** Open [`RebookingAgentConfig.java`](src/main/java/com/example/springai/agents/showcase/RebookingAgentConfig.java) and ask:
> - "What changes if I replace SelectionPolicy.first() with SelectionPolicy.all()?"
> - "How would I rebuild the Evaluator-Optimizer pattern as a graph with a cycle?"
> - "How would I keep paused runs across a restart with a FileCheckpointStore?"

## Best Practices

- **Start simple** — begin with basic workflows before adding complexity. Use the simplest pattern that meets your requirements.
- **Design for reliability** — implement clear error handling, use type-safe responses where possible, and build in validation at each step.
- **Consider trade-offs** — balance latency vs. accuracy, evaluate when to use parallel processing, and choose between fixed workflows and dynamic agents.

## Next Steps

Congratulations — you've completed the Spring AI for Beginners course! You now have hands-on experience with chat, memory, prompt engineering, RAG, tools, MCP, and agentic workflows.

To go further, explore the [Spring AI Documentation](https://docs.spring.io/spring-ai/reference/) and the [Spring AI Examples Repository](https://github.com/spring-projects/spring-ai-examples). To follow Spring AI Agent on its way into Spring AI 3.0, read its [design notes](https://github.com/spring-projects-experimental/spring-ai-agent/blob/main/DESIGN.md) and [integration tests](https://github.com/spring-projects-experimental/spring-ai-agent/tree/main/integration-tests).

---

**Navigation:** [← Previous: Module 05 - MCP](../05-mcp/README.md) | [Back to Main](../README.md)
