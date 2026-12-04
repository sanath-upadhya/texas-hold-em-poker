import { useMutation, useQuery } from '@tanstack/react-query';
import { useServices } from '../../app/services';

/**
 * The free chip top-up: its status (refreshed when the balance may have changed) and a mutation
 * that claims it, putting the new balance straight into the cached user.
 */
export function useTopUp() {
  const { api, queryClient } = useServices();
  const status = useQuery({ queryKey: ['top-up'], queryFn: api.topUpStatus, staleTime: 0 });
  const claim = useMutation({
    mutationFn: api.topUp,
    onSuccess: (user) => {
      queryClient.setQueryData(['me'], user);
      void queryClient.invalidateQueries({ queryKey: ['top-up'] });
    },
  });
  return { status: status.data, claim };
}

export type TopUp = ReturnType<typeof useTopUp>;
