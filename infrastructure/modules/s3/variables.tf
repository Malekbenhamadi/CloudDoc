variable "name_prefix" {
  type = string
}

variable "frontend_bucket_name" {
  type = string
}

variable "documents_bucket_name" {
  type = string
}

variable "document_noncurrent_version_retention_days" {
  type    = number
  default = 30
}

variable "tags" {
  type    = map(string)
  default = {}
}
