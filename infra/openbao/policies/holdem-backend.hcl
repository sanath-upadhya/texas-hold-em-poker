# The backend may read its own secrets and nothing else.
path "secret/data/holdem" {
  capabilities = ["read"]
}
