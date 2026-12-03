# OpenBao server configuration for local Docker Compose.
# (The image's entrypoint loads every file in /openbao/config automatically.)
#
# Storage: OpenBao's built-in Raft storage, single node, encrypted at rest by OpenBao and kept in
# the "openbao-data" volume.
# TLS is disabled because traffic stays on the private Compose network (the host port is bound
# to 127.0.0.1 only). Enable TLS before running this anywhere else.

storage "raft" {
  path    = "/openbao/file"
  node_id = "openbao-1"
}

listener "tcp" {
  address     = "0.0.0.0:8200"
  tls_disable = true
}

api_addr      = "http://openbao:8200"
cluster_addr  = "http://openbao:8201"
ui            = true
disable_mlock = true
