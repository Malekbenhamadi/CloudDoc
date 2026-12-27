output "cluster_name" {
  value = aws_ecs_cluster.this.name
}
output "cluster_arn" {
  value = aws_ecs_cluster.this.arn
}
output "service_names" {
  value = { for k, v in aws_ecs_service.this : k => v.name }
}
output "ecr_repository_urls" {
  value = { for k, v in aws_ecr_repository.this : k => v.repository_url }
}
output "log_group_names" {
  value = { for k, v in aws_cloudwatch_log_group.this : k => v.name }
}
output "identity_jwt_secret_arn" {
  value = aws_secretsmanager_secret.identity_jwt.arn
}
