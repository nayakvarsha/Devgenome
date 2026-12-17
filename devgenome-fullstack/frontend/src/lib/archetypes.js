// One colour per Developer DNA archetype. Used by the genome strip, pills and DNA card.
export const ARCHETYPES = {
  Architect: { color: '#60A5FA', blurb: 'Plans before building — clean structure, low complexity, consistent delivery.' },
  Hacker: { color: '#F472B6', blurb: 'Moves fast — high velocity, lighter on tests, prototype-driven.' },
  Craftsman: { color: '#FBBF24', blurb: 'Polishes what exists — strong testing discipline and frequent refactoring.' },
  Researcher: { color: '#34D399', blurb: 'Explores broadly — diverse tech stack, experimental repos.' },
}

export const UNRATED_COLOR = '#64748B'

export const archetypeColor = (type) => ARCHETYPES[type]?.color ?? UNRATED_COLOR

export const scoreText = (v) => (v == null ? '–' : Math.round(v))
