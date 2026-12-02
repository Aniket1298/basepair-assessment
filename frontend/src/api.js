async function requestJson(path, options = {}) {
  const response = await fetch(path, {
    ...options,
    headers: { Accept: 'application/json', ...options.headers },
  })
  if (!response.ok) {
    const problem = await response.json().catch(() => null)
    throw new Error(problem?.detail || `Request failed (HTTP ${response.status})`)
  }
  return response.json()
}

export function listPipelines() {
  return requestJson('/api/pipelines')
}

export function createPipeline(pipeline) {
  return requestJson('/api/pipelines', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(pipeline),
  })
}

export async function latestExecution(pipelineId) {
  const runs = await requestJson(`/api/pipelines/${encodeURIComponent(pipelineId)}/executions?limit=1`)
  return runs[0] ?? null
}

export function queueExecution(pipelineId) {
  return requestJson(`/api/pipelines/${encodeURIComponent(pipelineId)}/executions`, {
    method: 'POST',
  })
}
