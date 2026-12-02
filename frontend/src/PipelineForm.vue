<script setup>
import { ref } from 'vue'
import { createPipeline } from './api.js'

const emit = defineEmits(['created', 'cancel'])
let nextId = 1
const newTask = () => ({
  id: `task-${nextId++}`, name: '', type: 'DELAY', duration: 1, deps: [],
  url: '', urlError: '', timeoutSeconds: 10,
})
const name = ref('')
const description = ref('')
const tasks = ref([newTask()])
const saving = ref(false)
const error = ref('')

function removeTask(id) {
  tasks.value = tasks.value.filter(task => task.id !== id)
  for (const task of tasks.value) {
    task.deps = task.deps.filter(dependency => dependency !== id)
  }
}

function validateUrl(task, value = task.url) {
  const input = value.trim()
  task.urlError = ''
  if (!input) {
    task.urlError = 'Enter a URL.'
  } else {
    try {
      const url = new URL(input)
      if (!/^https?:\/\/[^/?#]/i.test(input) || !url.hostname || url.username || url.password
          || /[\s#\\]/.test(input) || /^https?:\/\/[^/?#]*@/i.test(input)) {
        throw new Error('Invalid HTTP URL')
      }
    } catch {
      task.urlError = 'Enter a valid HTTP or HTTPS URL without credentials or a fragment.'
    }
  }
  return !task.urlError
}

async function save() {
  if (saving.value) return
  error.value = ''
  for (const task of tasks.value) {
    if (task.type === 'HTTP' && !validateUrl(task)) return
  }
  const pipeline = {
    name: name.value.trim(),
    description: description.value.trim(),
    tasks: tasks.value.map(task => {
      const base = { id: task.id, name: task.name.trim(), type: task.type, deps: task.deps }
      return task.type === 'HTTP'
        ? { ...base, url: task.url.trim(), timeoutSeconds: task.timeoutSeconds }
        : { ...base, duration: task.duration }
    }),
  }
  if (!pipeline.name || pipeline.tasks.some(task => !task.name)) {
    error.value = 'Enter a name for the pipeline and each task.'
    return
  }
  saving.value = true
  try {
    await createPipeline(pipeline)
    emit('created')
  } catch (failure) {
    error.value = failure instanceof TypeError ? 'Couldn’t reach the backend. Try again.' : failure.message
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <form class="panel" aria-labelledby="create-title" @submit.prevent="save">
    <h2 id="create-title">Create pipeline</h2>
    <fieldset :disabled="saving" class="fields">
      <p class="required-note">Fields marked <span aria-hidden="true">*</span> are required.</p>
      <label><span>Pipeline name <span class="required" aria-hidden="true">*</span></span>
        <input v-model="name" required maxlength="80" />
      </label>
      <label>Description (optional) <textarea v-model="description" maxlength="180" rows="2"></textarea></label>
      <fieldset v-for="(task, index) in tasks" :key="task.id" class="task">
        <legend>Task {{ index + 1 }}</legend>
        <label><span>Task name <span class="required" aria-hidden="true">*</span></span>
          <input v-model="task.name" required maxlength="60" />
        </label>
        <label><span>Task type <span class="required" aria-hidden="true">*</span></span>
          <select v-model="task.type" required><option value="DELAY">Delay</option><option value="HTTP">HTTP GET</option></select>
        </label>
        <template v-if="task.type === 'HTTP'">
          <label><span>URL <span class="required" aria-hidden="true">*</span></span>
            <input v-model="task.url" type="url" maxlength="2048" placeholder="https://example.com/health" required
              :aria-invalid="Boolean(task.urlError)"
              :aria-describedby="task.urlError ? `${task.id}-url-error` : undefined"
              @blur="validateUrl(task)"
              @invalid="validateUrl(task)"
              @input="task.urlError && validateUrl(task, $event.target.value)" />
          </label>
          <p v-if="task.urlError" :id="`${task.id}-url-error`" class="error" role="alert">{{ task.urlError }}</p>
          <small>Use a public HTTP or HTTPS URL. The task succeeds on HTTP 200.</small>
          <label><span>Timeout in seconds <span class="required" aria-hidden="true">*</span></span>
            <input v-model.number="task.timeoutSeconds" type="number" min="1" max="60" required />
          </label>
        </template>
        <label v-else><span>Delay in seconds <span class="required" aria-hidden="true">*</span></span>
          <input v-model.number="task.duration" type="number" min="0" step="any" required />
        </label>
        <fieldset v-if="tasks.length > 1" class="dependencies">
          <legend>Depends on</legend>
          <template v-for="(candidate, candidateIndex) in tasks" :key="candidate.id">
            <label v-if="candidate.id !== task.id" class="option">
              <input v-model="task.deps" type="checkbox" :value="candidate.id" />
              Task {{ candidateIndex + 1 }}{{ candidate.name.trim() ? ` · ${candidate.name.trim()}` : '' }}
            </label>
          </template>
        </fieldset>
        <button v-if="tasks.length > 1" type="button" @click="removeTask(task.id)">Remove task {{ index + 1 }}</button>
      </fieldset>
      <div class="actions">
        <button type="button" :disabled="tasks.length >= 50" @click="tasks.push(newTask())">Add task</button>
        <button type="submit" class="primary">Save pipeline</button>
        <button type="button" @click="emit('cancel')">Cancel</button>
      </div>
    </fieldset>
    <p v-if="saving" role="status">Saving pipeline…</p>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
  </form>
</template>

<style scoped>
.fields, .dependencies { border: 0; padding: 0; }
.fields, .task { display: grid; gap: 0.85rem; margin: 1rem 0 0; min-width: 0; }
.task { border: 1px solid #d5dfd9; border-radius: 0.5rem; padding: 1rem; }
label { display: grid; gap: 0.25rem; }
input:not([type="checkbox"]), textarea, select {
  font: inherit; color: inherit; padding: 0.45rem; border: 1px solid #8b9e94; border-radius: 0.35rem;
}
.option { display: flex; align-items: baseline; margin-top: 0.25rem; }
.actions { display: flex; gap: 0.5rem; flex-wrap: wrap; }
.task button { justify-self: start; }
.primary { background: #173b31; color: #fff; }
.error, .required { color: #862a25; }
.required-note { margin: 0; color: #4d6158; font-size: 0.875rem; }
input[aria-invalid="true"] { border-color: #862a25; }
</style>
