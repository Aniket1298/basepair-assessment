async function getJson(path) {
  const response = await fetch(path, { headers: { Accept: 'application/json' } })
  if (!response.ok) {
    throw new Error(`Request failed (HTTP ${response.status})`)
  }
  return response.json()
}

export function listPipelines() {
  return getJson('/api/pipelines')
}

export async function latestExecution(pipelineId) {
  const runs = await getJson(`/api/pipelines/${encodeURIComponent(pipelineId)}/executions?limit=1`)
  return runs[0] ?? null
}
