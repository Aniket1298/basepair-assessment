<script setup>
import { ref } from 'vue'
import { createPipeline } from './api.js'

const emit = defineEmits(['created', 'cancel'])
let nextId = 1
const newTask = () => ({ id: `task-${nextId++}`, name: '', duration: 1, deps: [] })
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

async function save() {
  if (saving.value) return
  error.value = ''
  const pipeline = {
    name: name.value.trim(),
    description: description.value.trim(),
    tasks: tasks.value.map(task => ({ ...task, name: task.name.trim() })),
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
      <label>Pipeline name <input v-model="name" required maxlength="80" /></label>
      <label>Description (optional) <textarea v-model="description" maxlength="180" rows="2"></textarea></label>
      <fieldset v-for="(task, index) in tasks" :key="task.id" class="task">
        <legend>Task {{ index + 1 }}</legend>
        <label>Task name <input v-model="task.name" required maxlength="60" /></label>
        <label>Delay in seconds <input v-model.number="task.duration" type="number" min="0" step="any" required /></label>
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
input:not([type="checkbox"]), textarea {
  font: inherit; color: inherit; padding: 0.45rem; border: 1px solid #8b9e94; border-radius: 0.35rem;
}
.option { display: flex; align-items: baseline; margin-top: 0.25rem; }
.actions { display: flex; gap: 0.5rem; flex-wrap: wrap; }
.task button { justify-self: start; }
.primary { background: #173b31; color: #fff; }
.error { color: #862a25; }
</style>
