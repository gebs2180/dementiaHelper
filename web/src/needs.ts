/**
 * The home page asks the family's questions; each question is a "need" that maps to one or more directory categories
 * (V3 migration). Plain language, about grade 6. Order within a need is by distance, then name: never by quality.
 */
export type Need = {
  slug: string
  question: string
  hint: string
  /** Page heading on the need's own page. */
  title: string
  intro: string
  /** Empty: every category. */
  categories: readonly string[]
  /** Clinical trials get their own layout: the study's own words, and a link to the full record. */
  trials?: boolean
  /** Only phone and online help, from anywhere in the country. */
  nationalOnly?: boolean
}

export const NEEDS: readonly Need[] = [
  {
    slug: 'support-groups',
    question: 'Where can I talk with people who get it?',
    hint: 'Support groups near you, by phone and online',
    title: 'Support groups',
    intro: 'Meet other families caring for someone with dementia. Most groups are free.',
    categories: ['support_group'],
  },
  {
    slug: 'help-at-home',
    question: 'How do I get help at home?',
    hint: 'Home care, and someone to help you plan care',
    title: 'Help at home',
    intro: 'People who can help with care at home, and care advisors who can help you plan.',
    categories: ['care_consultation', 'home_care'],
  },
  {
    slug: 'a-break',
    question: 'I need a break. Who can help?',
    hint: 'Adult day programs and short stays (respite)',
    title: 'Taking a break',
    intro: 'Day programs and short stays give you time to rest while your person is cared for.',
    categories: ['adult_day', 'respite'],
  },
  {
    slug: 'care-homes',
    question: 'How do we choose a care home?',
    hint: 'Memory care, nursing homes, and help choosing',
    title: 'Care homes',
    intro: 'Memory care and nursing homes, and services that help you choose one.',
    categories: ['placement_advice', 'residential_care'],
  },
  {
    slug: 'paying-for-care',
    question: 'How do we pay for care?',
    hint: 'Medicare, insurance, benefits and waivers',
    title: 'Paying for care',
    intro: 'Help with Medicare, insurance, and programs that can pay for some care.',
    categories: ['insurance_medicare', 'benefits_waivers'],
  },
  {
    slug: 'legal',
    question: 'What legal papers do we need?',
    hint: 'Legal help for families',
    title: 'Legal help',
    intro: 'Legal help with papers like a power of attorney or a will.',
    categories: ['legal'],
  },
  {
    slug: 'veterans',
    question: 'Is there help for veterans?',
    hint: 'Services for veterans and their families',
    title: 'Help for veterans',
    intro: 'Services for veterans living with dementia and their families.',
    categories: ['veterans'],
  },
  {
    slug: 'hospice',
    question: 'What help is there near the end of life?',
    hint: 'Hospice care',
    title: 'Hospice',
    intro: 'Hospice care brings comfort and support near the end of life, at home or in a care home.',
    categories: ['hospice'],
  },
  {
    slug: 'learn',
    question: 'What is happening, and what comes next?',
    hint: 'Learning about dementia, and classes for caregivers',
    title: 'Learning about dementia',
    intro: 'Places to learn about dementia, and classes that teach caregiving skills.',
    categories: ['disease_education', 'caregiver_education'],
  },
  {
    slug: 'specialists',
    question: 'Where are dementia specialists?',
    hint: 'Clinics and doctors who focus on dementia',
    title: 'Specialists',
    intro:
      'Clinics and doctors who focus on dementia. We list them by distance or by name. We do not rank them or say who is best.',
    categories: ['specialist'],
  },
  {
    slug: 'research',
    question: 'Can we join a research study?',
    hint: 'Clinical trials, in the study’s own words',
    title: 'Research studies',
    intro:
      'Research studies (clinical trials) that are looking for people. We show what each study says about itself. We do not recommend any study. Talk with your doctor before joining one.',
    categories: ['clinical_trial'],
    trials: true,
  },
  {
    slug: 'phone-online',
    question: 'Who can I call or find online?',
    hint: 'Helplines and online programs, anywhere in the U.S.',
    title: 'Help by phone and online',
    intro: 'Helplines and online programs you can use from anywhere in the United States.',
    categories: [],
    nationalOnly: true,
  },
]

export const STAGES: readonly { title: string; needs: readonly string[] }[] = [
  { title: 'Help right now', needs: ['support-groups', 'help-at-home', 'a-break'] },
  { title: 'Planning ahead', needs: ['care-homes', 'paying-for-care', 'legal', 'veterans', 'hospice'] },
  { title: 'Learning and research', needs: ['learn', 'specialists', 'research'] },
  { title: 'From anywhere', needs: ['phone-online'] },
]

export function needBySlug(slug: string | undefined) {
  return NEEDS.find((n) => n.slug === slug)
}

/** The counties around Columbus served by the Central Ohio Area Agency on Aging (docs/seed-verified.md). */
export const COUNTIES = ['Delaware', 'Fairfield', 'Fayette', 'Franklin', 'Licking', 'Madison', 'Pickaway', 'Union'] as const
