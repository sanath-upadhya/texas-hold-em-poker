# What openbao-init may do on every start after the first (infra/openbao/init.sh). The first run
# sets everything up with OpenBao's initial root token and then revokes it; this policy is all
# that is left. It can read or create the app's secrets and hand the backend a fresh login, but
# it can't change any policy, AppRole setting, mount or auth method.

# The app's secrets and the Grafana admin password (created if missing).
path "secret/data/holdem" {
  capabilities = ["create", "read"]
}
path "secret/data/grafana" {
  capabilities = ["create", "read"]
}

# The backend's login: read its role id, list, issue and destroy its secret ids.
path "auth/approle/role/holdem-backend/role-id" {
  capabilities = ["read"]
}
path "auth/approle/role/holdem-backend/secret-id" {
  capabilities = ["create", "update", "list"]
}
path "auth/approle/role/holdem-backend/secret-id-accessor/destroy" {
  capabilities = ["update"]
}
