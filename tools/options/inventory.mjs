import { readFileSync, readdirSync } from 'node:fs'

export function inventory(minimum = 2) {
  const rows = []
  for (const root of ['api', 'bot', 'mini-app', 'polling']) {
    for (const path of readdirSync(root + '/src', { recursive: true }).sort()) {
      if (!path.endsWith('.scala')) continue
      const file = root + '/src/' + path.replaceAll('\\', '/')
      const s = readFileSync(file, 'utf8').replaceAll('\r', '')
      const group = file.includes('/tl/') ? 'tl' : root
      const declarations = /^( *)(?:(?:private(?:\[\w+\])?|final|sealed|abstract) )*(?:case class|class|enum|case) ([A-Z]\w*)(?:\[.*?\])?\(/gm
      for (const match of s.matchAll(declarations)) {
        const start = match.index + match[0].length
        let end = start
        let depth = 1
        while (end < s.length && depth) {
          if (s[end] === '(') depth++
          if (s[end] === ')') depth--
          end++
        }
        const opts = [...s.slice(start, end - 1).matchAll(/\b(\w+)`?\s*:\s*Option\[/g)].map(x => x[1])
        const name = match[2]
        if (opts.length < minimum) continue
        const path = [name]
        let indent = match[1].length
        if (indent) {
          const owners = /^( *)(?:(?:private|sealed|final) )*(?:object|enum) (\w+).*:$/gm
          for (const [, spaces, owner] of [...s.slice(0, match.index).matchAll(owners)].reverse()) {
            if (spaces.length >= indent) continue
            path.unshift(owner)
            indent = spaces.length
            if (!indent) break
          }
        }
        rows.push({ group, file, name, id: path.join('.'), opts })
      }
    }
  }
  return rows
}

if (import.meta.main) {
  for (const r of inventory()) console.log(r.group, r.id, r.opts.length, r.opts.join(' '))
}
