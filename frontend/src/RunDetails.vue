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
    <div class="task-table">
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
.run-details { flex: 0 0 100%; min-width: 0; border-top: 1px solid #d5dfd9; padding-top: 1rem; }
h3 { margin: 0; font-size: 1rem; }
.run-times { display: flex; flex-wrap: wrap; gap: 0.75rem 1.5rem; }
dt { color: #4d6158; font-size: 0.875rem; }
dd { margin: 0.2rem 0 0; }
.task-table { overflow-x: auto; }
table { width: 100%; border-collapse: collapse; font-size: 0.875rem; text-align: left; }
th, td { padding: 0.6rem; border-bottom: 1px solid #d5dfd9; vertical-align: top; }
td:nth-child(3), td:nth-child(4), td:nth-child(5) { white-space: nowrap; }
</style>
