import { BackLink } from '../ui'

/** How listings are checked, what we keep (nothing about you), and what we don't do (medical advice). */
export function AboutPage() {
  return (
    <>
      <BackLink />
      <h1>About Trailmark Care</h1>
      <p className="lead">
        Trailmark Care helps families living with dementia find support groups, helplines, research studies and care
        services in one place. It is free. We are starting in Central Ohio.
      </p>

      <h2>How we check listings</h2>
      <p>
        Every listing shows where its details came from and the date our team last checked them. Some details come
        straight from official lists, like government databases. A person on our team checks everything else before it
        appears here. If a listing hasn't been checked in a while, it says it may be out of date.
      </p>
      <h2>Tell us what you think</h2>
      <p>
        Trailmark Care is new, and we are trying it out in the Columbus area first. If a listing is wrong, out of date or
        missing something, use “Report a problem” at the bottom of that listing. You don't need to give your name.
      </p>

      <h2>What we don't do</h2>
      <ul>
        <li>We don't give medical advice, and we don't rank doctors or say who is best.</li>
        <li>We don't recommend research studies. We show what each study says about itself.</li>
        <li>We don't sell anything and we don't show ads.</li>
      </ul>

      <h2>Your privacy</h2>
      <ul>
        <li>You never need an account.</li>
        <li>We don't ask about anyone's health and we don't keep your location.</li>
        <li>We don't use trackers. Your text size choice stays on this device.</li>
      </ul>

      <h2>In an emergency</h2>
      <p>
        Call 911. For a mental health crisis, call or text 988. For dementia questions any time, day or night, call the
        Alzheimer's Association 24/7 Helpline at <a href="tel:+18002723900">800-272-3900</a>.
      </p>
    </>
  )
}
