import { useNavigate } from 'react-router';
import { useTour } from '../../app/services';
import { TOUR_LIST } from '../../core/tour/tours';

/**
 * The profile's Help card: takes any guided tour again. The only way to a tour on phones, where
 * the header has no room for the ? button.
 */
export function HelpCard() {
  const start = useTour((s) => s.start);
  const navigate = useNavigate();
  return (
    <section
      id="help"
      aria-labelledby="help-heading"
      className="flex flex-col gap-3 rounded-2xl border border-border bg-surface p-5 md:p-6"
    >
      <div>
        <h2 id="help-heading" className="text-lg font-semibold">
          Help
        </h2>
        <p className="text-[14px] text-muted">
          A short guided tour that points out what each button does. Pick one to see it again.
        </p>
      </div>
      <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
        {TOUR_LIST.map((tour) => (
          <button
            key={tour.id}
            type="button"
            onClick={() => {
              start(tour.id, tour.path);
              void navigate(tour.path);
            }}
            className="min-h-11 rounded-[10px] border border-border bg-surface-2 px-4 text-[15px] font-semibold text-text hover:bg-[#2c3a4d]"
          >
            {tour.name}
          </button>
        ))}
      </div>
    </section>
  );
}
