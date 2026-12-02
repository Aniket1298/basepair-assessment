<script setup>
defineProps({
  run: { type: Object, required: true },
  statusLabels: { type: Object, required: true },
})

const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'medium' })
const durationFormat = new Intl.NumberFormat(undefined, { maximumFractionDigits: 2 })

function formatTime(timestamp) {
  return timestamp == null ? '—' : dateFormat.format(timestamp)
}

function formatDuration(milliseconds) {
  if (milliseconds == null) return '—'
  return milliseconds < 1000
    ? `${durationFormat.format(milliseconds)} ms`
    : `${durationFormat.format(milliseconds / 1000)} s`
}
</script>

<template>
  <section class="run-details" aria-label="Latest run details">
    <h3>Latest run</h3>
    <dl class="run-times">
      <div><dt>Queued</dt><dd>{{ formatTime(run.queuedAt) }}</dd></div>
      <div><dt>Started</dt><dd>{{ formatTime(run.startedAt) }}</dd></div>
      <div><dt>Finished</dt><dd>{{ formatTime(run.endedAt) }}</dd></div>
    </dl>
    <div class="task-table" role="region" aria-label="Tasks in the latest run" tabindex="0">
      <table aria-label="Task execution details">
        <thead>
          <tr><th scope="col">Task</th><th scope="col">Status</th><th scope="col">Started</th>
            <th scope="col">Finished</th><th scope="col">Duration</th><th scope="col">Details</th></tr>
        </thead>
        <tbody>
          <tr v-for="task in run.tasks" :key="task.id">
            <th scope="row">{{ task.name }}</th>
            <td><span class="status" :data-status="task.status">{{ statusLabels[task.status] ?? task.status }}</span></td>
            <td>{{ formatTime(task.startedAt) }}</td>
            <td>{{ formatTime(task.endedAt) }}</td>
            <td>{{ formatDuration(task.durationMs) }}</td>
            <td>
              <div v-if="task.httpStatus != null">HTTP {{ task.httpStatus }}</div>
              <div v-if="task.error">{{ task.error }}</div>
              <span v-if="task.httpStatus == null && !task.error">—</span>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </section>
</template>

<style scoped>
.run-details { flex: 0 0 100%; min-width: 0; border-top: 1px solid var(--border); padding-top: 1rem; }
h3 { margin: 0; font-size: 1rem; }
.run-times { display: flex; flex-wrap: wrap; gap: 0.5rem; margin: 0.75rem 0; }
.run-times > div { flex: 1 1 12rem; padding: 0.55rem 0.75rem; background: #f4f7f5; border-radius: 0.5rem; }
dt { color: var(--ink-muted); font-size: 0.8125rem; }
dd { margin: 0.2rem 0 0; font-size: 0.875rem; font-variant-numeric: tabular-nums; }
.task-table { overflow-x: auto; border: 1px solid var(--border); border-radius: 0.6rem; }
.task-table:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
table { width: 100%; border-collapse: collapse; font-size: 0.875rem; text-align: left; }
th, td { padding: 0.65rem 0.7rem; border-bottom: 1px solid var(--border); vertical-align: top; }
thead th { white-space: nowrap; background: #edf4ef; color: #354a40; font-size: 0.8125rem; }
tbody tr:last-child > * { border-bottom: 0; }
tbody tr:nth-child(even) { background: #fafcfb; }
tbody th { min-width: 5rem; }
td:nth-child(3), td:nth-child(4), td:nth-child(5) { white-space: nowrap; font-variant-numeric: tabular-nums; }
td:last-child { min-width: 10rem; }
</style>
