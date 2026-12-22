import assert from 'node:assert/strict'
import { posix as path } from 'node:path'

// Scaladoc gives an opaque type's holder and nested object their own pages,
// and exposes the public name on the package page.
export function newtypes(pages, aliases) {
  const sources = new Map()
  const packages = new Map()
  for (const [file, node] of pages) {
    if (!file.startsWith('stelegram/types/') || !file.endsWith('Holder$.html')) continue
    const [companion] = node.children
    assert(companion && node.children.length === 1 && node.name === companion.name + 'Holder', file)
    const name = companion.name
    const dir = path.dirname(file)
    const target = dir + '/' + name + '.html'
    const object = companion.location.join('/') + '.html'
    assert(!pages.has(target) && pages.has(object), target)

    const pkg = dir + '.html'
    if (!packages.has(pkg)) packages.set(pkg, [])
    packages.get(pkg).push({ name, href: path.basename(dir) + '/' + name + '.html' })
    aliases.set(dir + '.html#' + name + '-0', target)
    aliases.set('stelegram/types.html#' + name + '-0', target)
    aliases.set(file + '#' + name + '-0', target)
    const type = { name, target, object, owner: dir.replaceAll('/', '.') }
    sources.set(file, { ...type, section: 'holder' })
    sources.set(object, { ...type, section: 'companion' })
    Object.assign(node, { name, kind: 'type', location: [...node.location.slice(0, -1), name], children: [] })
  }

  function search(entry) {
    const [file, hash] = entry.l.split('#')

    // A package export may only produce a val. Index the holder as its public opaque type.
    if (packages.has(file) && aliases.has(entry.l)) return false
    const source = sources.get(file)
    if (!source) return true
    if (!hash && source.section === 'holder') {
      Object.assign(entry, { l: source.target + '#', d: source.owner, k: 'type',
        n: source.name, t: 'opaque type ' + source.name })
      return true
    }
    if (!hash || entry.k === 'type') return false
    entry.l = source.target + '#' + hash
    entry.d = source.owner + '.' + source.name
    return true
  }

  function resolve(ref) {
    if (aliases.has(ref)) return aliases.get(ref)
    const [file, hash] = ref.split('#')
    const source = sources.get(file)
    if (source) return source.target + '#' + (hash || source.section)
  }

  return { sources, packages, search, resolve }
}

// Show one opaque type per file alongside the existing child packages.
export function scalarPackage(html, types) {
  const links = types.map(({ name, href }) =>
    '<div class="documentableElement" id="' + name + '-0"><div class="signature">' +
    '<span t="k">opaque type </span><a class="documentableName" href="' + href + '">' + name + '</a></div></div>')
  return html
    .replace(/^( *)<section id="Classlikes">\n[\s\S]*?^\1<\/section>/m, () => links.join('\n'))
    .replace('<li><a href="#Classlikes">Classlikes</a></li>', '')
    .replace(/^( *)<section id="Exports">\n[\s\S]*?^\1<\/section>/m, '')
    .replace(/<li><a href="#Exports">.*?<\/ul><\/li>/, '')
}

function section(id, title, contents) {
  return '<section id="' + id + '"><h2 class="h500">' + title + '</h2>' + contents + '</section>'
}

export function scalarPage({ name, target }, holder, companion) {
  const header = holder.slice(0, holder.indexOf('<div class="main-signature'))
    .replaceAll(name + 'Holder$', name).replaceAll(name + 'Holder', name)
    .replace('micon ob', 'micon ty')
  const signature = body => '<div class="main-signature mono-small-block"><div class="signature">' + body + '</div></div>'
  const main = signature('<span t="k">opaque type </span><a id="' + name + '-0" href="' + path.basename(target) + '">' + name + '</a>')
  const usage = '<p><code>import stelegram.types.' + name + '</code></p>'

  // Preserve the compiler-rendered signatures and IDs for apply, value and givens.
  const cards = [...companion.matchAll(/^( *)<div class="documentableElement" id="([^"]+)"[^\n]*\n[\s\S]*?^\1<\/div>/gm)]
  const extension = holder.match(/^( *)<div>\n +<span class="groupHeader"><span t="k">extension [\s\S]*?^\1<\/div>/m)
  assert(cards.some(([, , id]) => id.startsWith('apply-')) && extension, target)
  const members = section('companion', 'Companion object',
    signature('<span t="k">object </span>' + name) + cards.map(card => card[0]).join('\n'))
  const access = section('extensions', 'Extension methods', extension[0])
  const implementation = section('holder', 'Holder object',
    signature('<span t="k">object </span>' + name + 'Holder') +
    '<p>Public aliases</p><pre><code class="language-scala">type ' + name + ' = ' + name + 'Holder.' + name +
    '\nval ' + name + ': ' + name + 'Holder.' + name + '.type</code></pre>')
  const footer = holder.slice(holder.indexOf('</div><div id="toc"'))
    .replace(/<ul class="toc-list">.*<\/ul><\/nav>/, '<ul class="toc-list">' +
      '<li><a href="#companion">Companion object</a></li>' +
      '<li><a href="#extensions">Extension methods</a></li>' +
      '<li><a href="#holder">Holder object</a></li></ul></nav>')
  return header + main + usage + members + access + implementation + footer
}
