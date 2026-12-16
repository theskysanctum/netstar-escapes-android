// Builds the wallpaper library that the Android app downloads from:
//   library/catalog.json          the list of wallpapers (title, kind, size, url)
//   library/html/<id>.html        the 50 animated web wallpapers from netshell-escapes
//   library/video/<id>.mp4        looping video wallpapers
//
// The GitHub workflow runs this on every change to the workflow or this script and commits the
// result back to main. Run it by hand with: node scripts/build-library.mjs

import { execFileSync } from 'node:child_process'
import { createRequire } from 'node:module'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'

const ROOT = process.cwd()
const LIB = path.join(ROOT, 'library')
const RAW = 'https://raw.githubusercontent.com/theskysanctum/netshell-escapes-android/main/'

fs.rmSync(LIB, { recursive: true, force: true })
fs.mkdirSync(path.join(LIB, 'html'), { recursive: true })
fs.mkdirSync(path.join(LIB, 'video'), { recursive: true })

// The web scenes come from the Windows NetShell Escapes source, unchanged.
const source = path.join(os.tmpdir(), 'netshell-escapes-src')
fs.rmSync(source, { recursive: true, force: true })
execFileSync('git', ['clone', '--depth', '1', 'https://github.com/theskysanctum/netshell-escapes.git', source], { stdio: 'inherit' })

const require = createRequire(import.meta.url)
const templates = require(path.join(source, 'electron', 'templates.js'))
const entries = []

for (const [id, entry] of Object.entries(templates.BUILT_IN)) {
  entries.push({ id, title: entry.title, kind: 'html', html: entry.html })
}
for (const letter of ['a', 'b', 'c', 'd', 'e', 'f']) {
  const group = require(path.join(source, 'electron', 'scenes', `web-${letter}.js`))
  for (const [id, entry] of Object.entries(group)) {
    entries.push({ id, title: entry.title, kind: 'html', html: entry.html })
  }
}

const wallpapers = []
for (const entry of entries) {
  const file = path.join(LIB, 'html', `${entry.id}.html`)
  fs.writeFileSync(file, entry.html, 'utf8')
  wallpapers.push({
    id: entry.id,
    title: entry.title,
    kind: 'html',
    bytes: Buffer.byteLength(entry.html, 'utf8'),
    url: `${RAW}library/html/${entry.id}.html`,
  })
}

// Short looping colour-wash videos drawn with ffmpeg, one per mood.
const videos = [
  { id: 'video-neon-drift', title: 'Neon drift', hue: 't*20' },
  { id: 'video-prism-flow', title: 'Prism flow', hue: 't*15+90' },
  { id: 'video-dusk-haze', title: 'Dusk haze', hue: 't*22+190' },
  { id: 'video-tide-glow', title: 'Tide glow', hue: 't*17+260' },
]

for (const video of videos) {
  const out = path.join(LIB, 'video', `${video.id}.mp4`)
  execFileSync('ffmpeg', [
    '-y', '-loglevel', 'error',
    '-f', 'lavfi', '-i', 'testsrc2=size=540x960:rate=24',
    '-vf', `gblur=sigma=45,hue=h=${video.hue}`,
    '-t', '8',
    '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '30',
    '-pix_fmt', 'yuv420p', '-movflags', '+faststart', '-an',
    out,
  ], { stdio: 'inherit' })
  wallpapers.push({
    id: video.id,
    title: video.title,
    kind: 'video',
    bytes: fs.statSync(out).size,
    url: `${RAW}library/video/${video.id}.mp4`,
  })
}

const catalog = {
  version: 1,
  updated: new Date().toISOString(),
  wallpapers,
}
fs.writeFileSync(path.join(LIB, 'catalog.json'), JSON.stringify(catalog, null, 2) + '\n', 'utf8')
console.log(`library: ${wallpapers.length} wallpapers (${wallpapers.filter((w) => w.kind === 'video').length} video)`)
