// Scala 3 Scaladoc emits a page for each companion. Combine matching pairs
// using the generated menu as the index, including nested TL constructors.
import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'
import { posix as path } from 'node:path'
import { newtypes, scalarPackage, scalarPage } from './newtypes.mjs'

const site = process.argv[2]
assert(site, 'Expected a Scaladoc output directory')
const read = file => readFileSync(path.join(site, file), 'utf8')
const write = (file, data) => writeFileSync(path.join(site, file), data)
const menuFile = 'dynamicSideMenu.json'
const searchFile = 'scripts/searchData.js'
const menu = JSON.parse(read(menuFile))
const fileOf = node => node.location.join('/') + '.html'
const pages = new Map()
const companions = new Map()
const aliases = new Map()

// Scaladoc links a field using an exported type to its forwarding val.
// Route it to the defining class or type alias instead.
function indexModels(results) {
  for (const { d, k, n, l } of results) {
    if (!['class', 'trait', 'type', 'enum'].includes(k)) continue
    const pkg = d.match(/^stelegram\.(bot|types|miniapp|tl)\.[a-z.]+$/)
    if (!pkg) continue
    const namespace = d.match(/^stelegram\.tl\.namespaces\.\w+\.(\w+)(?:\.|$)/)
    const root = 'stelegram/' + pkg[1] + (namespace ? '/' + namespace[1] : '')
    aliases.set(root + '.html#' + n + '-0', l.replace(/#$/, ''))
  }
}

function combine(node) {
  pages.set(fileOf(node), node)
  node.children.forEach(combine)
  node.children = node.children.filter(child => {
    if (child.kind !== 'object') return true
    const file = fileOf(child)
    const target = file.replace(/\$\.html$/, '.html')
    const type = pages.get(target)
    if (!type || !['class', 'trait', 'enum'].includes(type.kind) || child.name !== type.name) return true
    companions.set(file, target)
    type.children.push(...child.children)
    return false
  })
}
combine(menu.api)

const endContent = '</div><div id="toc"'
function between(html, start, end) {
  const from = html.indexOf(start)
  const to = html.indexOf(end, from)
  assert(from >= 0 && to > from, 'Unexpected Scaladoc layout near ' + start)
  return html.slice(from, to)
}

function merge(main, object) {
  const intro = between(object, '<div class="main-signature', '<section id="attributes">') + '</div>'

  // Keep the object's documentation and members. The page already has a
  // diagram, navigation and filter controls for the type.
  const members = object.includes('<section id="members-list">')
    ? between(object, '<div class="membersList ', endContent).trim().replace(/<\/section>$/, '')
    : ''
  const nested = object.match(/href="#members-list">Members list<\/a>(<ul>.*<\/ul>)<\/li><\/ul><\/nav>/)?.[1] ?? ''
  const scoped = html => html.replaceAll(' id="', ' id="companion-').replaceAll(' href="#', ' href="#companion-')
  const body = scoped(intro + members)
  const nav = '<li><a href="#companion">Companion object</a>' + scoped(nested) + '</li>'
  const section = '<section id="companion"><h2 class="h500">Companion object</h2>' + body + '</section>'
  assert(main.includes(endContent) && main.includes('</ul></nav>'), 'Missing Scaladoc contents')
  for (const [, id] of section.matchAll(/<section id="([^"]+)"/g))
    assert(nav.includes('href="#' + id + '"'), 'Missing Scaladoc navigation for ' + id)
  return main.replace(endContent, () => section + endContent)
    .replace('</ul></nav>', () => nav + '</ul></nav>')
}

function link(file, hash) {
  return file.replace(/\$\.html$/, '.html') + '#companion' + (hash ? '-' + hash : '')
}

function updateLinks(html, file, scalars) {
  const dir = path.dirname(file)
  const merged = ref => companions.has(path.join(dir, ref))
  if (scalars.packages.has(file)) html = scalarPackage(html, scalars.packages.get(file))
  if (/^stelegram\/(bot|types|miniapp|tl)\.html$/.test(file)) {
    html = html.replace(/^( *)<section id="Exports">\n[\s\S]*?^\1<\/section>/m, '')
      .replace(/<li><a href="#Exports">.*?<\/ul><\/li>/, '')
  }

  // Each member card has its closing div on a line with matching indentation.
  // Leave standalone objects and the corresponding class/trait cards intact.
  return html.replace(/^( *)<div class="documentableElement">\n[\s\S]*?^\1<\/div>/gm, card => {
    const object = card.match(/>object <\/span><\/span><a href="([^"]+)" t="n" class="documentableName /)
    return object && merged(object[1]) ? '' : card
  }).replace(/href="([^"#]*\.html(?:#[^"]*)?)"/g, (original, ref) => {
    const definition = scalars.resolve(path.join(dir, ref))
    return definition ? 'href="' + path.relative(dir, definition) + '"' : original
  }).replace(/href="([^"#]*\$\.html)(?:#([^"]*))?"/g, (original, ref, hash) =>
    merged(ref) ? 'href="' + link(ref, hash) + '"' : original)
}

if (companions.size) {
  const search = read(searchFile)
  const results = JSON.parse(search.slice(search.indexOf('['), search.lastIndexOf(']') + 1))
  indexModels(results)
  const scalars = newtypes(pages, aliases)
  const seen = new Set()
  const index = results.filter(entry => {
    if (!scalars.search(entry)) return false
    if (seen.has(entry.l)) return false
    seen.add(entry.l)
    const [file, hash] = entry.l.split('#')
    if (!companions.has(file)) return true
    if (!hash && entry.k === 'object') return false
    entry.l = link(file, hash)
    return true
  })

  const indexedTypes = index.filter(entry => entry.k === 'type' && entry.t.startsWith('opaque type '))
  assert.equal(indexedTypes.length, scalars.sources.size / 2, 'Missing newtypes in Scaladoc search')

  for (const file of pages.keys()) {
    if (companions.has(file)) continue
    const scalar = scalars.sources.get(file)
    if (scalar) {
      if (scalar.section === 'holder') {
        const html = scalarPage(scalar, read(file), read(scalar.object))
        write(scalar.target, updateLinks(html, scalar.target, scalars))
      }
      continue
    }
    const original = read(file)
    const object = file.slice(0, -5) + '$.html'
    const html = companions.has(object) ? merge(original, read(object)) : original
    const updated = updateLinks(html, file, scalars)
    if (updated !== original) write(file, updated)
  }

  // Old bookmarks, including links to individual companion methods, still work.
  for (const [file, { target, section }] of scalars.sources) {
    const href = path.basename(target)
    write(file, '<!doctype html><meta charset="utf-8"><title>Opaque type</title>' +
      '<script>location.replace(' + JSON.stringify(href) + ' + (location.hash || "#' + section + '"))</script>' +
      '<a href="' + href + '#' + section + '">Opaque type</a>')
  }
  console.log('Scaladoc newtype pages:', scalars.sources.size / 2)
  for (const [file, target] of companions) {
    const href = path.basename(target) + '#companion'
    write(file, '<!doctype html><meta charset="utf-8"><title>Companion object</title>' +
      '<script>location.replace(' + JSON.stringify(href) + ' + (location.hash ? "-" + location.hash.slice(1) : ""))</script>' +
      '<a href="' + href + '">Companion object</a>')
  }
  write(searchFile, 'pages = ' + JSON.stringify(index) + ';\n')

  // Some members have no expandable details. Deep links must still initialize.
  const ux = 'scripts/ux.js'
  write(ux, read(ux).replaceAll('btn.classList.toggle(', 'btn?.classList.toggle('))
  write(menuFile, JSON.stringify(menu))
}
console.log('Scaladoc companion pages merged:', companions.size)
