<script setup>
import { onMounted, onUnmounted, reactive, ref } from 'vue'
import { latestExecution, listPipelines, queueExecution } from './api.js'
import PipelineForm from './PipelineForm.vue'
import RunDetails from './RunDetails.vue'

const pipelines = ref([])
const loading = ref(true)
const loadFailed = ref(false)
const showForm = ref(false)
const submissions = reactive(new Map())
const expandedPipelines = reactive(new Set())
let latestLoad = 0
let pollTimer
let polling = false
let disposed = false
const statusLabels = {
  PENDING: 'Pending',
  QUEUED: 'Queued',
  RUNNING: 'Running',
  SUCCEEDED: 'Succeeded',
  FAILED: 'Failed',
  SKIPPED: 'Skipped',
}

async function loadPipelines() {
  const load = ++latestLoad
  loading.value = true
  loadFailed.value = false
  try {
    const definitions = await listPipelines()
    const runs = await Promise.allSettled(definitions.map(({ id }) => latestExecution(id)))
    if (load !== latestLoad) return
    pipelines.value = definitions.map((pipeline, index) => ({
      ...pipeline,
      latestRun: runs[index].status === 'fulfilled' ? runs[index].value : null,
      status: runs[index].status === 'fulfilled'
        ? runs[index].value?.status ?? 'NEVER_RUN'
        : 'UNAVAILABLE',
    }))
  } catch {
    if (load === latestLoad) loadFailed.value = true
  } finally {
    if (load === latestLoad) loading.value = false
  }
}

function pipelineCreated() {
  showForm.value = false
  loadPipelines()
}

async function runPipeline(pipeline) {
  const { id } = pipeline
  if (submissions.get(id)?.pending) return
  submissions.set(id, { pending: true })
  try {
    const run = await queueExecution(id)
    expandedPipelines.add(id)
    const row = pipelines.value.find(item => item.id === id)
    if (row) {
      row.status = run.status
      row.latestRun = run
    }
    submissions.set(id, { pending: true, message: 'Run queued.' })
    await loadPipelines()
  } catch (failure) {
    submissions.set(id, {
      pending: false,
      error: failure instanceof TypeError
        ? 'Couldn’t confirm the run. Refresh to check its status.'
        : failure.message,
    })
  } finally {
    submissions.get(id).pending = false
  }
}

async function refreshActiveRuns() {
  if (loading.value || polling) return
  const active = pipelines.value
    .filter(({ status }) => status === 'QUEUED' || status === 'RUNNING')
    .map(row => ({ row, snapshot: row.latestRun }))
  if (!active.length) return

  polling = true
  const load = latestLoad
  try {
    await Promise.allSettled(active.map(async ({ row, snapshot }) => {
      const run = await latestExecution(row.id)
      // A manual refresh or a newer queue response can supersede this poll.
      if (!disposed && load === latestLoad && row.latestRun === snapshot && run) {
        row.latestRun = run
        row.status = run.status
      }
    }))
  } finally {
    polling = false
  }
}

onMounted(() => {
  loadPipelines()
  pollTimer = window.setInterval(refreshActiveRuns, 1000)
})

onUnmounted(() => {
  disposed = true
  window.clearInterval(pollTimer)
})
</script>

<template>
  <header class="topbar">
    <span class="brand">Workflow</span>
  </header>
  <main class="workspace">
    <div class="heading">
      <div>
        <h1>Pipelines</h1>
        <p>See the latest execution status for each pipeline.</p>
      </div>
      <div class="heading-actions">
        <button v-if="!showForm" type="button" class="create-action" @click="showForm = true">Create pipeline</button>
        <button type="button" :disabled="loading" @click="loadPipelines">Refresh</button>
      </div>
    </div>

    <PipelineForm v-if="showForm" @created="pipelineCreated" @cancel="showForm = false" />
    <p v-if="loading && !pipelines.length" class="panel" role="status">Loading pipelines…</p>
    <p v-else-if="loadFailed" class="panel" role="alert">
      Couldn’t load pipelines. Check that the backend is running, then select Refresh.
    </p>
    <p v-else-if="!pipelines.length" class="panel">No pipelines yet.</p>
    <ul v-if="pipelines.length" class="pipeline-list" aria-label="Saved pipelines">
      <li v-for="pipeline in pipelines" :key="pipeline.id" class="pipeline">
        <div class="pipeline-title">
          <h2>{{ pipeline.name }}</h2>
          <p v-if="pipeline.description">{{ pipeline.description }}</p>
          <small>{{ pipeline.tasks.length }} {{ pipeline.tasks.length === 1 ? 'task' : 'tasks' }}</small>
        </div>
        <div class="run-actions">
          <span class="status" :data-status="pipeline.status">
            {{ statusLabels[pipeline.status] ?? (pipeline.status === 'NEVER_RUN' ? 'Never run' : 'Status unavailable') }}
          </span>
          <button type="button" class="run-action" :aria-label="`Run pipeline: ${pipeline.name}`"
            :disabled="submissions.get(pipeline.id)?.pending" @click="runPipeline(pipeline)">
            {{ submissions.get(pipeline.id)?.pending ? 'Queueing…' : 'Run pipeline' }}
          </button>
          <button v-if="pipeline.latestRun" type="button" class="details-action"
            :aria-expanded="expandedPipelines.has(pipeline.id)"
            @click="expandedPipelines.has(pipeline.id) ? expandedPipelines.delete(pipeline.id) : expandedPipelines.add(pipeline.id)">
            {{ expandedPipelines.has(pipeline.id) ? 'Hide run details' : 'View latest run' }}
          </button>
        </div>
        <p v-if="submissions.get(pipeline.id)?.error" class="run-feedback run-error" role="alert">
          {{ submissions.get(pipeline.id).error }}
        </p>
        <p v-else-if="submissions.get(pipeline.id)?.message" class="run-feedback" role="status">
          {{ submissions.get(pipeline.id).message }}
        </p>
        <RunDetails v-if="expandedPipelines.has(pipeline.id) && pipeline.latestRun"
          :run="pipeline.latestRun" :status-labels="statusLabels" />
      </li>
    </ul>
  </main>
</template>

<style>
:root {
  font-family: system-ui, sans-serif;
  color: #192b24;
  background: #f4f7f5;
  --ink-muted: #52665c;
  --border: #dbe5df;
  --accent: #21634d;
}

body { margin: 0; }
.topbar { background: #173b31; color: #fff; padding: 1rem max(1.25rem, calc((100% - 58rem) / 2)); }
.brand { font-size: 1.125rem; font-weight: 700; }
.workspace { max-width: 64rem; margin: 0 auto; padding: clamp(1.5rem, 5vw, 3rem) 1.25rem; }
.topbar { padding-inline: max(1.25rem, calc((100% - 64rem) / 2)); }
.heading, .pipeline { display: flex; align-items: center; justify-content: space-between; gap: 1rem; flex-wrap: wrap; }
.heading-actions, .run-actions { display: flex; gap: 0.5rem; flex-wrap: wrap; align-items: center; }
.run-feedback { flex-basis: 100%; margin: 0; }
.run-error { color: #862a25; }
h1 { margin: 0; font-size: clamp(1.75rem, 4vw, 2.4rem); letter-spacing: -0.035em; }
h2 { margin: 0; font-size: 1.125rem; }
p { margin: 0.4rem 0; }
small, .heading p { color: var(--ink-muted); }
button { font: inherit; background: #fff; color: inherit; border: 1px solid #abbcb2; border-radius: 0.55rem; padding: 0.5rem 0.9rem; cursor: pointer; }
button:not(:disabled):hover { background: #edf4ef; }
button:focus-visible { outline: 2px solid var(--accent); outline-offset: 3px; }
.create-action { background: var(--accent); color: #fff; border-color: var(--accent); font-weight: 600; }
.create-action:not(:disabled):hover { background: #194e3d; }
.run-action { background: #eaf4ee; color: #1b543e; border-color: #b8d5c4; font-weight: 600; }
.details-action[aria-expanded="true"] { background: #f0f5f2; }
button:disabled { opacity: 0.65; cursor: default; }
.panel, .pipeline { background: #fff; border: 1px solid var(--border); border-radius: 0.85rem; padding: 1rem 1.25rem; overflow-wrap: anywhere; box-shadow: 0 2px 5px #192b2408; }
.panel, .pipeline-list { margin: 1.5rem 0 0; }
.pipeline-list { list-style: none; padding: 0; display: grid; gap: 0.75rem; }
.pipeline { min-width: 0; }
.pipeline-title { min-width: 0; }
.status { display: inline-flex; align-items: center; gap: 0.35rem; white-space: nowrap; background: #edf0ee; color: #35463f; border-radius: 999px; padding: 0.3rem 0.65rem; font-size: 0.8125rem; line-height: 1.2; font-weight: 600; }
.status::before { content: ""; flex: 0 0 0.4rem; height: 0.4rem; border-radius: 50%; background: currentColor; }
.status[data-status="RUNNING"] { background: #e1edff; color: #234a82; }
.status[data-status="SUCCEEDED"] { background: #dff3e6; color: #21583a; }
.status[data-status="FAILED"] { background: #fbe8e7; color: #862a25; }
.status[data-status="QUEUED"] { background: #fff0cb; color: #70501a; }
</style>
