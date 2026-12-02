import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

const windows = process.platform === 'win32'
const frontend = new URL('../frontend/', import.meta.url)
const backend = new URL('../backend/', import.meta.url)

function run(command, args, cwd, env = process.env) {
  const result = spawnSync(command, args, {
    cwd: fileURLToPath(cwd),
    env,
    stdio: 'inherit',
    shell: windows, // Windows npm and Maven launchers are .cmd files.
  })
  if (result.error) {
    console.error(`Could not run ${command}. Check the prerequisites in README.md. ${result.error.message}`)
  }
  if (result.status !== 0) process.exit(result.status ?? (result.signal ? 130 : 1))
}

const npm = windows ? 'npm.cmd' : 'npm'
run(npm, ['ci', '--include=dev', '--no-audit', '--no-fund'], frontend)
run(npm, ['run', 'build'], frontend)

const port = process.env.PORT || '8080'
const address = process.env.SERVER_ADDRESS || '127.0.0.1'
console.log(`Starting application at http://${address}:${port}/`)
run(windows ? 'mvn.cmd' : 'mvn', ['spring-boot:run'], backend, {
  ...process.env,
  PORT: port,
  SERVER_ADDRESS: address,
  SPRING_WEB_RESOURCES_STATIC_LOCATIONS: new URL('dist/', frontend).href,
})
