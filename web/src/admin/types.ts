import { createContext, useContext } from 'react'
import type { components } from '../api.gen'
import type { Me } from '../api'

type Schemas = components['schemas']

type Nullable<T, K extends keyof T> = Omit<T, K> & { [P in K]: T[P] | null }

/** A listing as admins edit it. Optional fields come back null (the generated type marks them all required). */
export type ResourceInput = Nullable<
  Schemas['ResourceInput'],
  | 'addressLine'
  | 'city'
  | 'county'
  | 'disclosure'
  | 'email'
  | 'hours'
  | 'location'
  | 'market'
  | 'ownership'
  | 'phone'
  | 'postalCode'
  | 'region'
  | 'sourceUrl'
  | 'summary'
  | 'website'
>

export type ResourceStatus = Schemas['ResourceView']['status']

export type ResourceView = Omit<
  Nullable<Schemas['ResourceView'], 'lastVerifiedAt' | 'lastVerifiedBy' | 'sourceName'>,
  'resource'
> & { resource: ResourceInput }

export type Proposal = Omit<
  Nullable<
    Schemas['ProposedChangesProposal'],
    | 'baseVersion'
    | 'extractedBy'
    | 'proposalNote'
    | 'proposedBy'
    | 'resourceId'
    | 'reviewNote'
    | 'reviewedAt'
    | 'reviewedBy'
    | 'source'
    | 'sourceId'
  >,
  'proposed'
> & { proposed: ResourceInput | null }

export type ProposalReview = {
  changedFields: string[]
  current: ResourceView | null
  listingChangedSinceProposed: boolean
  proposal: Proposal
}

export type ProblemReport = Nullable<
  Schemas['ProblemReportsReport'],
  'details' | 'resolutionNote' | 'resolvedAt' | 'resolvedBy' | 'resourceName'
>

/** A topic's good places to start, as admins see them (Highlights.java). */
export type CategoryHighlights = Schemas['HighlightsCategoryHighlights']

export type ResourceType = Schemas['ResourceInput']['type']
export type Format = Schemas['ResourceInput']['formats'][number]
export type DementiaType = Schemas['ResourceInput']['dementiaTypes'][number]
export type Ownership = Schemas['ResourceInput']['ownership']

export const TYPE_LABELS: Record<ResourceType, string> = {
  ORGANIZATION: 'Organization',
  SUPPORT_GROUP: 'Support group',
  HELPLINE: 'Helpline',
  PROGRAM: 'Program',
  PROVIDER: 'Provider',
  FACILITY: 'Facility',
  TRIAL: 'Clinical trial',
}

export const STATUS_LABELS: Record<ResourceStatus, string> = {
  DRAFT: 'Draft',
  LIVE: 'Live',
  STALE: 'Stale',
  RETIRED: 'Retired',
}

/** Who is signed in, loaded once by the admin shell. */
export const MeContext = createContext<Me | null>(null)

export function useMe() {
  return useContext(MeContext)
}

export function isAdmin(me: Me | null) {
  return !!me?.roles.includes('ADMIN')
}

export function canReview(me: Me | null) {
  return !!me && (me.roles.includes('ADMIN') || me.roles.includes('REVIEWER'))
}
