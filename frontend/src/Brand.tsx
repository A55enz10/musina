export function Brand({ caption = false }: { caption?: boolean }) {
  return (
    <div className="brand">
      <img className="brand-logo" src="/assets/brand/musina-logo.svg" alt="" width="44" height="44" />
      <span className="brand-name">
        <img
          className="brand-wordmark"
          src="/assets/brand/musina-wordmark-gold.svg"
          alt="Musina"
          width="116"
          height="30"
        />
        {caption && <span className="brand-caption">I conti di casa.</span>}
      </span>
    </div>
  );
}
